package dgir.core.ir.types.traits;

import dgir.core.debug.Location;
import dgir.core.ir.types.Expression;
import dgir.core.ir.types.Literal;
import dgir.core.ir.types.Symbol;
import dgir.core.ir.types.Type;
import dgir.core.ir.types.TypeInferenceSolver;
import java.util.List;

public interface ICommonSolver<
  E extends Expression<E, T>,
  T extends Type<T>,
  SolverT extends TypeInferenceSolver<SolverT, E, T>
> extends IBaseSolver<E, T, SolverT> {
  public abstract E App(E func, List<E> args);

  public abstract E Abs(List<Symbol<E, T>> params, E body);

  public abstract E Ann(E body, T type);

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
