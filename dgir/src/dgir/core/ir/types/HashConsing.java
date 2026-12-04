package dgir.core.ir.types;

import java.util.HashMap;
import java.util.Objects;
import java.util.Optional;

/**
 * A utility class for hash consing (hash-based canonicalization) of
 * expressions.
 * Hash consing ensures that structurally identical expressions are represented
 * by the same
 * object in memory, reducing redundancy and improving efficiency for equality
 * checks and
 * memory usage.
 *
 * @param <E> The type of the expression, which must extend {@link Expression}.
 * @param <T> The type of the type associated with the expression, which must
 *            extend {@link Type}.
 */
public class HashConsing<E extends Expression<E, T>, T extends Type<T>, S> {
  public sealed interface Owner<E, S> {
    public record Root<E, S>() implements Owner<E, S> {
      @Override
      public String toString() {
        return "root";
      }
    }

    public record Instance<E, S>(E definition, Optional<E> scope, S key) implements Owner<E, S> {
      @Override
      public boolean equals(Object obj) {
        return obj instanceof Instance<?, ?> other
            && this.definition == other.definition
            && this.scope.orElse(null) == other.scope.orElse(null)
            && this.key.equals(other.key);
      }

      @Override
      public int hashCode() {
        return Objects.hash(
            System.identityHashCode(this.definition),
            System.identityHashCode(this.scope.orElse(null)),
            this.key);
      }

      @Override
      public String toString() {
        return "instance(" + Integer.toHexString(System.identityHashCode(this.definition)) + ", " + this.key + ")";
      }
    }
  }

  public record InstanceKey<E, S>(E expr, Owner<E, S> owner, S solution) {
  }

  public HashMap<InstanceKey<E, S>, E> hashConsedExprs;

  /**
   * Initializes a new instance with an empty map for storing canonical
   * expressions.
   */
  public HashConsing() {
    this.hashConsedExprs = new HashMap<>();
  }

  public HashConsing(HashConsing<E, T, S> other) {
    this.hashConsedExprs = other.hashConsedExprs;
  }

  /**
   * The instance owning the expressions consed here.
   */
  protected Owner<E, S> owner() {
    return new Owner.Root<>();
  }

  /**
   * Retrieves the canonical instance of the given expression instantiated
   * under the given solution. If no instance is stored yet, the expression is
   * added to the map and returned.
   *
   * @param expr     the expression to canonicalize.
   * @param solution the solution the expression is instantiated under.
   * @return The canonical instance for this expression/solution pair.
   */
  public E getConsed(E expr, S solution) {
    var key = new InstanceKey<>(expr, this.owner(), solution);
    var existing = this.hashConsedExprs.putIfAbsent(key, expr);
    return existing != null ? existing : expr;
  }

}
