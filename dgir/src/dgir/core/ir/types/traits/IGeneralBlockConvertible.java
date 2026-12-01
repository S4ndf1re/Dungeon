package dgir.core.ir.types.traits;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.apache.commons.lang3.tuple.Pair;

import dgir.core.ir.Value;
import dgir.core.ir.types.Expression;
import dgir.core.ir.types.GeneralBlock;
import dgir.core.ir.types.Literal;
import dgir.core.ir.types.Symbol;
import dgir.core.ir.types.Type;
import dgir.core.ir.types.TypeInferenceSolver;
import dgir.core.ir.types.TypingException;
import dgir.core.ir.types.compatibility.ExprOrOperator;
import dgir.core.traits.ISymbol;

public interface IGeneralBlockConvertible<
  E extends Expression<E, T>,
  T extends Type<T>,
  SolverT extends TypeInferenceSolver<SolverT, E, T>
    & ICommonSolver<E, T, SolverT>
> {
  private List<
    Pair<Symbol<E, T>, Pair<E, Boolean>>
  > createPossiblyRecursiveMixBindingsFromSimpleBindings(
    List<Pair<Symbol<E, T>, E>> bindings
  ) {
    // Mark recursive functions: a binding is recursive when its converted
    // expression can reach its own symbol through the block's reference
    // graph (self-reference or a cycle through other bindings).
    var symbols = bindings.stream().map(Pair::getLeft).toList();
    var isRecursive = new boolean[bindings.size()];

    // Iterate over each binding, to see if it can reach itself
    for (int start = 0; start < bindings.size(); start++) {
      // DFS: can `start` reach itself via at least one reference edge?
      var visited = new boolean[bindings.size()];
      var stack = new ArrayDeque<Integer>();
      for (int j = 0; j < bindings.size(); j++) {
        if (bindings.get(start).getRight().containsSymbol(symbols.get(j))) {
          stack.push(j);
          visited[j] = true;
        }
      }
      // After collecting all reachable symbols from the same env, try to find the
      // actuall calls to the start symbol!
      while (!stack.isEmpty() && !isRecursive[start]) {
        var current = stack.pop();
        if (
          bindings.get(current).getRight().containsSymbol(symbols.get(start))
        ) {
          isRecursive[start] = true;
          break;
        }
        // Collect all further reaching symbols, to iterate deeper into the search
        for (int j = 0; j < bindings.size(); j++) {
          if (
            j != current &&
            !visited[j] &&
            bindings.get(current).getRight().containsSymbol(symbols.get(j))
          ) {
            visited[j] = true;
            stack.push(j);
          }
        }
      }
    }

    var polyBindings = new ArrayList<Pair<Symbol<E, T>, Pair<E, Boolean>>>();
    for (int i = 0; i < bindings.size(); i++) {
      polyBindings.add(
        Pair.of(
          symbols.get(i),
          Pair.of(bindings.get(i).getRight(), isRecursive[i])
        )
      );
    }

    return polyBindings;
  }


  /**
   * Convert a {@link GeneralBlock} to an algorithm specific {@link Expression}
   *
   * @param block the block to convert
   * @return the converted {@link Expression}
   */
  public default E generalBlockToInferenceExpr(GeneralBlock block) {
    var solver = (SolverT)this;
    if (solver.convertedBlockCache.containsKey(block)) {
      return solver.convertedBlockCache.get(block);
    }

    ArrayList<Pair<Symbol<E, T>, E>> bindings = new ArrayList<>();
    Optional<Symbol<E, T>> lastValue = Optional.empty();

    for (var op : block.getOperations()) {
      var opOutput = op.getOutput();
      if (opOutput.isPresent()) {
        Symbol<E, T> sym = Symbol.of(opOutput.get().getValue());
        var expr = solver.asExpression(ExprOrOperator.of(op));
        if (expr.containsSymbol(sym)) {
          throw new TypingException.CyclicSymbolAssignment(sym, expr);
        }
        bindings.add(Pair.of(sym, expr));
        lastValue = Optional.of(sym);
      } else {
        /*
         * NOTE: handle everything as a returnable value, even though something like a
         * function is not actually a expression! This is done to correctly typecheck
         * each function and their parameters!
         */
        Symbol<E, T> sym = null;
        if (op.asOp() instanceof ISymbol isym) {
          sym = Symbol.of(isym.getSymbol());
        } else {
          sym = Symbol.of(new Value());
        }
        var expr = solver.asExpression(ExprOrOperator.of(op));
        // A named symbol (e.g. a function) may reference itself: that is
        // recursion, not an invalid cycle.
        if (!(op.asOp() instanceof ISymbol) && expr.containsSymbol(sym)) {
          throw new TypingException.CyclicSymbolAssignment(sym, expr);
        }
        bindings.add(Pair.of(sym, expr));
        lastValue = Optional.of(sym);
      }
    }

    E innerLet = null;
    if (lastValue.isPresent()) {
      var sequence = new ArrayList<>(
        bindings
          .stream()
          .filter(
            bnd ->
              !bnd.getRight().isA(IAbstraction.class) && !bnd.getLeft().isUsed()
          )
          .map(bnd -> solver.Var(bnd.getLeft()))
          .toList()
      );

      // In this case, the previous filter filtered the value, hence leading to
      // missing value within the sequence!
      if (bindings.getLast().getLeft().isUsed()) {
        sequence.add(solver.Var(bindings.getLast().getLeft()));
      }

      var polyBindings = createPossiblyRecursiveMixBindingsFromSimpleBindings(
        bindings
      );

      innerLet = solver.LetPoly(polyBindings, solver.Seq(sequence));
    } else {
      innerLet = solver.Let(bindings, solver.Lit(new Literal.Unit()));
    }

    var resultExpr = solver.Block(innerLet);
    solver.convertedBlockCache.put(block, resultExpr);
    return resultExpr;
  }
}
