package dgir.core.ir.types.traits;

import dgir.core.debug.Location;
import dgir.core.ir.types.Expression;
import dgir.core.ir.types.Literal;
import dgir.core.ir.types.Symbol;
import dgir.core.ir.types.Type;
import dgir.core.ir.types.TypeInferenceSolver;
import java.util.List;
import org.apache.commons.lang3.tuple.Pair;

public interface ICommonSolver<
  E extends Expression<E, T>,
  T extends Type<T>,
  SolverT extends TypeInferenceSolver<SolverT, E, T>
> {
  public abstract E Var(Symbol<E, T> symbol);

  public abstract E Let(List<Pair<Symbol<E, T>, E>> bindings, E body);

  /**
   * Create a mixed let/let-rec binding group: bindings flagged recursive
   * take part in the group's monomorphic core (OCaml's {@code let rec}),
   * non-recursive bindings generalize immediately after their own
   * definition. The default treats every binding as recursive, matching
   * {@link #Let}.
   */
  public default E LetPoly(
    List<Pair<Symbol<E, T>, Pair<E, Boolean>>> bindings,
    E body
  ) {
    return Let(
      bindings
        .stream()
        .map(bnd -> Pair.of(bnd.getLeft(), bnd.getRight().getLeft()))
        .toList(),
      body
    );
  }

  public abstract E Seq(List<E> exprs);

  public abstract E Lit(Literal lit);

  public abstract E App(E func, List<E> args);

  public abstract E Abs(List<Symbol<E, T>> params, E body);

  public abstract E Ann(E body, T type);

  public abstract E Block(E body);

  public default E Var(Location loc, Symbol<E, T> symbol) {
    var expr = Var(symbol);
    expr.setLocation(loc);
    return expr;
  }

  public default E Let(
    Location loc,
    List<Pair<Symbol<E, T>, E>> bindings,
    E body
  ) {
    var expr = Let(bindings, body);
    expr.setLocation(loc);
    return expr;
  }

  public default E Seq(Location loc, List<E> exprs) {
    var expr = Seq(exprs);
    expr.setLocation(loc);
    return expr;
  }

  public default E Lit(Location loc, Literal lit) {
    var expr = Lit(lit);
    expr.setLocation(loc);
    return expr;
  }

  public default E App(Location loc, E func, List<E> args) {
    var expr = App(func, args);
    expr.setLocation(loc);
    return expr;
  }

  public default E Abs(Location loc, List<Symbol<E, T>> params, E body) {
    var expr = Abs(params, body);
    expr.setLocation(loc);
    return expr;
  }

  public default E Ann(Location loc, E body, T type) {
    var expr = Ann(body, type);
    expr.setLocation(loc);
    return expr;
  }

  public default E Block(Location loc, E body) {
    var expr = Block(body);
    expr.setLocation(loc);
    return expr;
  }

  public abstract T Arrow(T from, T to);

  public default T ArrowChain(@SuppressWarnings("unchecked") T... types) {
    return ArrowChain(List.of(types));
  }

  public default T ArrowChain(List<T> types) {
    assert types.size() >=
      2 : "to construct an arrow chain, at least two types are required";

    T finalType = types.get(types.size() - 1);
    for (int i = types.size() - 2; i >= 0; i--) {
      finalType = Arrow(types.get(i), finalType);
    }

    return finalType;
  }
}
