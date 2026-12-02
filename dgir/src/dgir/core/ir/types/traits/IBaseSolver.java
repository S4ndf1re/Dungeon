package dgir.core.ir.types.traits;

import dgir.core.debug.Location;
import dgir.core.ir.types.Expression;
import dgir.core.ir.types.Literal;
import dgir.core.ir.types.Symbol;
import dgir.core.ir.types.Type;
import dgir.core.ir.types.TypeInferenceSolver;
import java.util.List;
import org.apache.commons.lang3.tuple.Pair;

public interface IBaseSolver<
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

  public abstract E Block(E body);

  public abstract E Lit(Literal lit);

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

  public default E LetPoly(
    Location loc,
    List<Pair<Symbol<E, T>, Pair<E, Boolean>>> bindings,
    E body
  ) {
    var expr = LetPoly(bindings, body);
    expr.setLocation(loc);
    return expr;
  }

  public default E Seq(Location loc, List<E> exprs) {
    var expr = Seq(exprs);
    expr.setLocation(loc);
    return expr;
  }

  public default E Block(Location loc, E body) {
    var expr = Block(body);
    expr.setLocation(loc);
    return expr;
  }

  public default E Lit(Location loc, Literal lit) {
    var expr = Lit(lit);
    expr.setLocation(loc);
    return expr;
  }
}
