package dgir.core.ir.types;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import dgir.core.debug.Location;
import dgir.core.ir.Block;
import dgir.core.ir.Operation;
import dgir.core.ir.Value;
import dgir.core.ir.types.compatibility.ExprOrOperator;
import dgir.core.ir.types.traits.ICell;
import dgir.core.ir.types.traits.IExpressionCell;
import dgir.core.ir.types.traits.IVariable;

public abstract class Expression<E extends Expression<E, T>, T extends Type<T>> extends ExprOrOperator<E, T> {
  protected Optional<T> inferredType;
  protected Optional<Operation> underlyingOperation;
  protected Optional<E> parentScopeExpression;
  protected Optional<Integer> parentScopePosition;
  protected Optional<InstantiateOperation<E, T>> instantiationCallback;
  protected Location location;

  public Expression() {
    this.inferredType = Optional.empty();
    this.underlyingOperation = Optional.empty();
    this.parentScopeExpression = Optional.empty();
    this.parentScopePosition = Optional.empty();
    this.instantiationCallback = Optional.empty();
    this.location = Location.UNKNOWN;
  }

  public Expression(Location loc) {
    this.inferredType = Optional.empty();
    this.underlyingOperation = Optional.empty();
    this.parentScopeExpression = Optional.empty();
    this.parentScopePosition = Optional.empty();
    this.instantiationCallback = Optional.empty();
    this.location = loc;
  }

  public Expression(Expression<E, T> other) {
    this.inferredType = other.inferredType;
    this.underlyingOperation = other.underlyingOperation;
    this.parentScopeExpression = other.parentScopeExpression;
    this.parentScopePosition = other.parentScopePosition;
    this.instantiationCallback = other.instantiationCallback;
    this.location = other.location;
  }

  @FunctionalInterface
  public interface InstantiateOperation<E extends Expression<E, T>, T extends Type<T>> {
    public Operation instantiate(E expr);
  }

  @Override
  public int hashCode() {
    return Objects.hash(this.inferredType,
        this.parentScopeExpression.isPresent() ? System.identityHashCode(this.parentScopeExpression.get()) : 0,
        this.parentScopePosition);
  }

  @Override
  public boolean equals(Object obj) {
    return obj instanceof Expression expr && this.inferredType.equals(expr.inferredType)
        && this.parentScopeExpression.orElse(null) == expr.parentScopeExpression.orElse(null)
        && this.parentScopePosition.equals(expr.parentScopePosition);
  }

  @Override
  public boolean isExpr() {
    return true;
  }

  @Override
  public boolean isOperator() {
    return false;
  }

  @Override
  public E getExpr() {
    return (E) this;
  }

  public Location getLocation() {
    return this.location;
  }

  /**
   * Set the location of the Expression.
   * As the location is not included in the hashCode or equality,
   * this is always safe
   */
  public void setLocation(Location loc) {
    this.location = loc;
  }

  /**
   * The expression holding the state of this expression. A cell (see
   * {@link IExpressionCell}) is transparent: its inferred type, underlying
   * operation and parent scope are the ones of the expression it references.
   */
  private Expression<E, T> stateHolder() {
    Expression<E, T> holder = this;
    while (holder instanceof IExpressionCell) {
      holder = holder.unwrapOrThis();
    }
    return holder;
  }

  public void setInferredType(Optional<T> inferredType) {
    this.stateHolder().inferredType = Optional.ofNullable(inferredType.orElse(null));
  }

  public Optional<T> getInferredType() {
    return this.stateHolder().inferredType;
  }

  public boolean isA(Class<?> clazz) {
    return clazz.isInstance(this);
  }

  /**
   * Collect a list of all child expressions. I.e. all expressions that are found
   * to be children in the expression tree of the called on {@link Expr}.
   *
   * <p>
   * This method is used to automatically recurse down the expression tree to
   * build all polymorphic instances.
   *
   * @return the list of all children {@link ExprOrOperator}
   */
  public abstract List<E> getChildren();

  /**
   * Some operations, like Let expressions don't really instantiate all bindings.
   * Instead, only the let bindings body is instantiated!
   * This method aims to only return the instantiable expressions, i.e. those that
   * would actually be instantiated in the Expr instantiation!
   *
   * <p>
   * By defaut, this returns all children, except when overwritten!
   *
   * @return the list of all children that would be instantiated on Expression
   *         instantiation
   */
  public List<E> getInstantiableChildren() {
    return this.getChildren();
  }

  public void reinstantiateSymbols() {
  }

  /**
   * Replaces all occurrences of {@code original} with {@code replacement},
   * mutating this expression IN PLACE instead of building a copied tree.
   *
   * <p>
   * Building a copied tree per replacement breaks structural sharing: every
   * call creates fresh instances, so nodes referenced by multiple parents
   * (e.g. a merge block referenced by two branches) or embedded subtrees (a
   * beta-reduced callee) get duplicated per reference path, which breaks block
   * deduplication during operation reconstruction.
   *
   * <p>
   * In-place replacement is only safe AFTER solving (e.g. within
   * {@link #reinstantiateSymbols()}), where the expression tree is private and
   * can be mutated freely. It is idempotent, so shared nodes reached via
   * several reference paths are handled correctly without memoization.
   *
   * @param original    the symbol to replace
   * @param replacement the replacement symbol
   */
  public abstract void replaceSymbol(Symbol<E, T> original, Symbol<E, T> replacement);

  /**
   * Whether this expression mentions the symbol anywhere: refers to it, or
   * binds it. The default searches all children, so an expression only
   * overrides this for what is not a child, such as the symbol a variable
   * refers to or the names an abstraction or let binds.
   *
   * @param symbol the symbol to look for
   * @return true if the symbol occurs in this expression
   */
  public boolean containsSymbol(Symbol<E, T> symbol) {
    return this.getChildren().stream().anyMatch(child -> child.containsSymbol(symbol));
  }

  public void setUnderlyingOperation(Operation op) {
    this.underlyingOperation = Optional.ofNullable(op);
  }

  public Optional<Operation> getUnderlyingOperation() {
    return this.stateHolder().underlyingOperation;
  }

  public Optional<E> getParentScopeExpr() {
    return this.stateHolder().parentScopeExpression;
  }

  public Optional<Integer> getParentScopePosition() {
    return this.stateHolder().parentScopePosition;
  }

  public void setParentScopeExpression(Optional<E> expr, Optional<Integer> position) {
    var holder = this.stateHolder();
    holder.parentScopeExpression = expr;
    holder.parentScopePosition = position;
  }

  /**
   * Re-points every parent-scope reference within the tree rooted at this
   * expression from {@code originalScope} to {@code newScope}.
   *
   * <p>
   * Parent-scope references are only ever created by let-style scopes (let rec /
   * let seq), since those are the only expressions acting as a parent scope.
   * Whenever such a scope is rebuilt (e.g. through {@link #replaceSymbol}), all
   * children still referencing the old instance
   * must be re-pointed to the new instance, or scope-based block reconstruction
   * ({@link #getAllChildrenForScopeExpression}) silently finds nothing.
   *
   * @param originalScope the old scope instance children currently reference
   * @param newScope      the new scope instance children should reference
   */
  @SuppressWarnings("unchecked")
  public void replaceParentScopeReferences(E originalScope, E newScope) {
    new ExpressionVisitor<E, T>(ExpressionVisitor.VisitOrder.IN_ORDER).visit((E) this, e -> {
      if (e.parentScopeExpression.isPresent() && e.parentScopeExpression.get() == originalScope) {
        e.setParentScopeExpression(Optional.of(newScope), e.parentScopePosition);
      }
    });
  }

  public void setInstantiateOperationCallback(InstantiateOperation<E, T> callback) {
    this.instantiationCallback = Optional.ofNullable(callback);
  }

  public Optional<InstantiateOperation<E, T>> getInstantiateOperationCallback() {
    return this.instantiationCallback;
  }

  @SuppressWarnings("unchecked")
  public E unwrapOrThis() {
    if (this instanceof IExpressionCell) {
      return ((IExpressionCell<E, T>) this).unwrap();
    }
    return (E) this;
  }

  /**
   * Creates a shallow copy of this expression: a new instance of the same
   * concrete type that references the SAME child expressions (not copies) and
   * carries the same state (inferred type, parent scope, underlying operation,
   * callbacks) as this expression. Only the node itself is duplicated.
   *
   * @return a new shallow copy of this expression node
   */
  public abstract E copy();

  public static class ExpressionVisitor<E extends Expression<E, T>, T extends Type<T>> {
    private Set<E> visited;
    private VisitOrder order;
    private VisitGetChildrenOption getChildrenOption;

    public ExpressionVisitor(VisitOrder order) {
      this.visited = Collections.newSetFromMap(new IdentityHashMap<>());
      this.order = order;
      this.getChildrenOption = VisitGetChildrenOption.ALL_CHILDREN;
    }

    public ExpressionVisitor(VisitOrder order, VisitGetChildrenOption getChildrenOption) {
      this.visited = Collections.newSetFromMap(new IdentityHashMap<>());
      this.order = order;
      this.getChildrenOption = getChildrenOption;
    }

    public static enum VisitOrder {
      IN_ORDER,
      POST_ORDER;
    }

    public static enum VisitGetChildrenOption {
      ALL_CHILDREN,
      ONLY_INSTANTIATED;
    }

    @FunctionalInterface
    public static interface Visitor<E extends Expression<E, T>, T extends Type<T>> {
      public void visit(E expr);
    }

    public static interface VisitState<E extends Expression<E, T>, T extends Type<T>> {
      public default void enter(E expr) {
      }

      public default void exit(E expr) {
      }
    }

    private boolean precheckVisit(E root, Visitor<E, T> visitor) {
      if (visitor == null) {
        return false;
      }
      if (this.visited.contains(root)) {
        return false;
      }
      this.visited.add(root);

      return true;
    }

    public void visit(E root, Visitor<E, T> visitor) {
      if (!this.precheckVisit(root, visitor)) {
        return;
      }

      if (root != null) {
        if (this.order == VisitOrder.IN_ORDER) {
          visitor.visit(root);
        }

        List<E> children = null;
        if (this.getChildrenOption == VisitGetChildrenOption.ALL_CHILDREN) {
          children = root.getChildren();
        } else {
          children = root.getInstantiableChildren();
        }
        for (var child : children) {
          this.visit(child, visitor);
        }

        if (this.order == VisitOrder.POST_ORDER) {
          visitor.visit(root);
        }
      }
    }

    public <S extends VisitState<E, T>> void visitWithState(E root, Visitor<E, T> visitor, S state) {
      if (!this.precheckVisit(root, visitor)) {
        return;
      }

      if (root != null) {
        if (this.order == VisitOrder.IN_ORDER) {
          visitor.visit(root);
        }

        // Enter and exit only around the children, as the root is visited from the
        // parent scope already
        state.enter(root);
        List<E> children = null;
        if (this.getChildrenOption == VisitGetChildrenOption.ALL_CHILDREN) {
          children = root.getChildren();
        } else {
          children = root.getInstantiableChildren();
        }
        for (var child : children) {
          this.visit(child, visitor);
        }
        state.exit(root);

        if (this.order == VisitOrder.POST_ORDER) {
          visitor.visit(root);
        }
      }
    }
  }

  @SuppressWarnings("unchecked")
  public final Optional<Symbol<E, T>> getOutputSymbol() {
    var assignedOp = this.getUnderlyingOperation();

    if (assignedOp.isPresent() && assignedOp.get().getOutput().isPresent()) {
      return Optional.of(Symbol.of(assignedOp.get().getOutputValueOrThrow()));
    }

    if (this instanceof IVariable) {
      return Optional.of(((IVariable<E, T>) this).getReferencedVariable());
    }

    return Optional.empty();
  }

  public final Value getOutputValue() {
    var symbol = this.getOutputSymbol();
    assert symbol.isPresent();
    return symbol.get().getValue();
  }

  public final dgir.core.ir.Type inferredTypeToIrType() {
    var inferredType = this.getInferredType();
    assert inferredType.isPresent();
    return inferredType.get().toIrType();
  }

  public final void fillBlockScoped(Block toFill) {
    var expressions = new ArrayList<E>();

    for (var body : this.getInstantiableChildren()) {
      var exprsForBlock = this.getAllChildrenForScopeExpression(body);
      assert exprsForBlock.stream().allMatch(e -> e.getUnderlyingOperation().isPresent());

      expressions.addAll(exprsForBlock);
    }

    expressions.sort((a, b) -> a.getParentScopePosition().get().compareTo(b.getParentScopePosition().get()));

    for (var expr : expressions) {
      toFill.addOperation(expr.getUnderlyingOperation().get());
    }
  }

  public final void fillOpScoped(Operation op, int regionIdx) {
    var toFill = op.getRegionOrThrow(regionIdx).getEntryBlock();
    this.fillBlockScoped(toFill);
  }

  public final List<E> getAllChildrenForScopeExpression(E body) {
    record VisitState<E extends Expression<E, T>, T extends Type<T>>(Set<E> withinThisBlock)
        implements dgir.core.ir.types.Expression.ExpressionVisitor.VisitState<E, T> {
    }
    var visitState = new VisitState<E, T>(Collections.newSetFromMap(new IdentityHashMap<>()));

    // NOTE: an operation can legitimately be carried by two expression nodes:
    // recursion-breaker cells (see ICell) are placeholders created while a
    // cyclically-referenced definition is still being instantiated, and they
    // share their underlying operation with the later resolved instance.
    // The resolved instance is the real child; the cell is skipped.
    // Any duplicate where NEITHER side is a cell is a hard bug somewhere down
    // the inference chain and must fail loudly here.
    var seenUnderlyingOps = Collections.newSetFromMap(new IdentityHashMap<Operation, Boolean>());
    new Expression.ExpressionVisitor<E, T>(Expression.ExpressionVisitor.VisitOrder.IN_ORDER).visitWithState(body, e -> {
      var parentScopeExpr = e.getParentScopeExpr();
      if (parentScopeExpr.isPresent() && this == parentScopeExpr.get()) {
        var underlying = e.getUnderlyingOperation();
        if (underlying.isPresent() && !seenUnderlyingOps.add(underlying.get())) {
          if (e instanceof ICell)
            return;
          throw new IllegalStateException(
              "Duplicate underlying operation '" + underlying.get().getDetails().ident()
                  + "' collected for scope " + this
                  + " on non-cell expression " + e.getClass().getSimpleName()
                  + " — this is a hard bug in the inference chain.");
        }
        visitState.withinThisBlock.add(e);
      }
    }, visitState);

    ArrayList<E> exprsInBlock = new ArrayList<>(visitState.withinThisBlock);
    assert exprsInBlock.stream().allMatch(e -> e.getParentScopePosition().isPresent());

    exprsInBlock.sort((a, b) -> a.getParentScopePosition().get().compareTo(b.getParentScopePosition().get()));

    return List.copyOf(exprsInBlock);
  }
}
