package dgir.core.ir.types;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.apache.commons.lang3.tuple.Pair;

import dgir.core.ir.types.Expression.ExpressionVisitor.VisitGetChildrenOption;
import dgir.core.ir.types.Expression.ExpressionVisitor.VisitOrder;
import dgir.core.ir.types.traits.IExpressionCell;
import dgir.core.ir.types.traits.IVariable;

public final class InstEnv<E extends Expression<E, T>, T extends Type<T>, S> extends HashConsing<E, T, S> {
  private Optional<InstEnv<E, T, S>> parentEnv;
  private E bindingExpression;
  private HashMap<Symbol<E, T>, Pair<E, Integer>> env;
  private HashMap<InstanceKey<E, S>, Optional<E>> visited;
  private HashMap<InstanceKey<E, S>, E> visitIdentities;
  private IdentityHashMap<E, List<IExpressionCell<E, T>>> memoryCells;
  private Owner<E, S> owner;

  public InstEnv(E expr) {
    this.parentEnv = Optional.empty();
    this.env = new HashMap<>();
    this.visited = new HashMap<>();
    this.visitIdentities = new HashMap<>();
    this.bindingExpression = expr;
    this.memoryCells = new IdentityHashMap<>();
    this.owner = new Owner.Root<>();
  }

  public InstEnv(InstEnv<E, T, S> parent, E expr) {
    super(parent);
    this.parentEnv = Optional.ofNullable(parent);
    this.env = new HashMap<>();
    this.bindingExpression = expr;

    // This is not a copy, but a completely shared reference!
    this.visited = parent.visited;
    this.visitIdentities = parent.visitIdentities;
    this.memoryCells = parent.memoryCells;
    this.owner = parent.owner;
  }

  public E getBindingExpression() {
    return this.bindingExpression;
  }

  /**
   * Retrieves the one object representing all visits of an expression under the
   * given solution. A cell resolves by reference to that object, so a recursive
   * visit must get the same one as the visit it refers back to.
   *
   * <p>
   * The result is not instantiated yet, hence this must stay apart from the hash
   * consing of instances.
   */
  public E getVisitIdentity(E expr, S solution) {
    var existing = this.visitIdentities.putIfAbsent(this.instanceKey(expr, solution), expr);
    return existing != null ? existing : expr;
  }

  /**
   * Everything in this env is instantiated within the instance owning it.
   */
  @Override
  protected Owner<E, S> owner() {
    return this.owner;
  }

  /**
   * The key of the given expression instantiated under the given solution, within
   * the instance owning everything in this env.
   */
  private InstanceKey<E, S> instanceKey(E expr, S solution) {
    return new InstanceKey<>(expr, this.owner, solution);
  }

  public InstEnv<E, T, S> forInstance(E definition, Optional<E> scope, S key) {
    // The instance env binds no symbols itself, hence it keeps the binding
    // expression of this env
    var instanceEnv = new InstEnv<E, T, S>(this, this.bindingExpression);
    instanceEnv.owner = new Owner.Instance<>(definition, scope, key);
    return instanceEnv;
  }

  /**
   * Collects all free type variables reachable from the given expression: the
   * ones of every expression within its subtree, and transitively the ones of
   * every binding referenced by a variable within it. A referenced binding is
   * instantiated as part of this expression (beta-reduction), so its type
   * variables decide this expression's instance as well, even when they do not
   * occur in any type of the subtree (e.g. a captured variable).
   *
   * <p>
   * The result is ordered by the type variable index to be deterministic.
   */
  public Set<TypeVar<T>> getReachableTypeVars(E expr) {
    var typeVars = new TreeSet<TypeVar<T>>(Comparator.comparingLong(TypeVar::getIndex));
    var seen = Collections.<E>newSetFromMap(new IdentityHashMap<>());
    var worklist = new ArrayDeque<E>();
    worklist.add(expr);

    while (!worklist.isEmpty()) {
      var current = worklist.poll();
      new Expression.ExpressionVisitor<E, T>(VisitOrder.IN_ORDER, VisitGetChildrenOption.ALL_CHILDREN)
          .visit(current, e -> {
            if (!seen.add(e)) {
              return;
            }
            e.getInferredType().ifPresent(ty -> typeVars.addAll(ty.freeTypeVars()));
            if (e instanceof IVariable<?, ?> variable) {
              var referenced = this.get(((IVariable<E, T>) variable).getReferencedVariable());
              referenced.filter(ref -> !seen.contains(ref)).ifPresent(worklist::add);
            }
          });
    }

    return typeVars;
  }

  public void put(Symbol<E, T> sym, E expr, int position) {
    this.env.put(sym, Pair.of(expr, position));
  }

  public Optional<E> get(Symbol<E, T> sym) {
    return this.getExprAndPosition(sym).map(value -> value.getLeft());
  }

  public Optional<Pair<E, Integer>> getExprAndPosition(Symbol<E, T> sym) {
    var lookedUp = this.env.get(sym);
    if (lookedUp == null && this.parentEnv.isPresent()) {
      return this.parentEnv.get().getExprAndPosition(sym);
    }
    return Optional.ofNullable(lookedUp);
  }

  public Optional<E> getScopeExpression(Symbol<E, T> sym) {
    var lookedUp = this.env.get(sym);
    if (lookedUp != null) {
      return Optional.ofNullable(this.bindingExpression);
    }

    if (lookedUp == null && this.parentEnv.isPresent()) {
      return this.parentEnv.get().getScopeExpression(sym);
    }

    return Optional.empty();
  }

  public void visit(E expr, S solution) {
    this.visited.put(this.instanceKey(expr, solution), Optional.empty());
  }

  public boolean isVisisted(E expr, S solution) {
    return this.visited.containsKey(this.instanceKey(expr, solution));
  }

  public void setSolution(E expr, S solution, E result) {
    var key = this.instanceKey(expr, solution);
    this.visited.compute(key, (k, v) -> Optional.of(result));
  }

  public boolean hasSolution(E expr, S solution) {
    var key = this.instanceKey(expr, solution);
    return this.visited.containsKey(key) && this.visited.get(key).isPresent();
  }

  public E getSolutionOrThrow(E expr, S solution) {
    if (!this.hasSolution(expr, solution)) {
      throw new RuntimeException("" + expr + " must have  a solution");
    }
    var key = this.instanceKey(expr, solution);
    return this.visited.get(key).get();
  }

  public Optional<E> getSolution(E expr, S solution) {
    var key = this.instanceKey(expr, solution);
    if (this.visited.containsKey(key)) {
      return this.visited.get(key);
    } else {
      return Optional.empty();
    }
  }

  public void addCellForExpr(E expr, IExpressionCell<E, T> cell) {
    this.memoryCells.computeIfAbsent(expr, e -> new ArrayList<>());

    this.memoryCells.get(expr).add(cell);
  }

  public List<IExpressionCell<E, T>> getCellsForExpressions(E expr) {
    if (this.memoryCells.containsKey(expr)) {
      return List.copyOf(this.memoryCells.get(expr));
    } else {
      return List.of();
    }
  }
}
