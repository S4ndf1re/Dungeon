import static dgir.dialect.arith.ArithOps.BinaryOp;
import static dgir.dialect.arith.ArithOps.ConstantOp;
import static dgir.dialect.arith.ArithAttrs.BinModeAttr.BinMode;
import static dgir.dialect.builtin.BuiltinAttrs.IntegerAttribute;
import static dgir.dialect.builtin.BuiltinOps.ProgramOp;
import static dgir.dialect.builtin.BuiltinTypes.IntegerT;
import static dgir.dialect.cf.CfOps.AssertOp;
import static dgir.dialect.cf.CfOps.BranchCondOp;
import static dgir.dialect.func.FuncOps.CallOp;
import static dgir.dialect.func.FuncOps.FuncOp;
import static dgir.dialect.func.FuncOps.ReturnOp;
import static dgir.dialect.func.FuncTypes.FuncType;

import dgir.core.analysis.OperationVerifier.VerifyOptions;
import dgir.core.debug.Location;
import dgir.core.ir.Block;
import dgir.core.ir.Dialect;
import dgir.core.ir.MaybeType;
import dgir.core.ir.Type;
import dgir.core.ir.TypeUniquer;
import dgir.core.ir.Value;
import dgir.core.ir.types.builtin.hmx.HMXInference;
import dgir.core.ir.types.compatibility.ConverterRegistry;
import dgir.core.ir.types.compatibility.ExprOrOperator;
import dgir.dialect.arith.ArithHMXConversion;
import dgir.dialect.builtin.BuiltinHMXConversion;
import dgir.dialect.builtin.BuiltinTypes.UnitType;
import dgir.dialect.cf.CfHMXConversion;
import dgir.dialect.func.FuncHMXConversion;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reconstructs the dsl {@code subtyped-annotation-function-test}:
 *
 * <pre>
 * (defn foo [a : integer]
 *   (if (&lt; a 10)
 *     (return (&lt; a 10))
 *     (return (&gt;= a 10))))
 * (defn bar [a : integer] (return (foo a)))
 * (defn main []
 *   (assert (= (bar 0) true))
 *   (assert (= (bar 10l) true)))
 * </pre>
 *
 * {@code bar} (and through it {@code foo}) is called with {@code int32} and
 * {@code int64}; both instances must be inferred independently.
 */
public class SubtypedAnnotationFunctionProgramTest {
  private static final Location LOC = Location.UNKNOWN;

  @BeforeAll
  public static void setup() {
    ConverterRegistry.registerDialect(HMXInference.class);
    Dialect.registerAllDialects();
    FuncHMXConversion.registerBuiltinHMXConversion();
    BuiltinHMXConversion.registerBuiltinHMXConversion();
    ArithHMXConversion.registerBuiltinHMXConversion();
    CfHMXConversion.registerBuiltinHMXConversion();
  }

  private static ProgramOp buildProgram() {
    ProgramOp programOp = new ProgramOp(LOC);
    var int32 = IntegerT.INT32();
    var int64 = IntegerT.INT64();
    var integerFn = FuncType.of(List.of(MaybeType.of(Type.fromParameterizedIdent("integer"))), MaybeType.of());

    // (defn foo [a : integer] ...)
    FuncOp foo = programOp.addOperation(new FuncOp(LOC, "foo", integerFn));
    // (defn bar [a : integer] (return (foo a)))
    FuncOp bar = programOp.addOperation(new FuncOp(LOC, "bar", integerFn));

    // foo body
    Value a = foo.getRegion().getRegionValue(0).orElseThrow();
    Block thenBlock = foo.addBlock(new Block());
    Block elseBlock = foo.addBlock(new Block());

    Block entry = foo.getEntryBlock();
    var ten = entry.addOperation(new ConstantOp(LOC, new IntegerAttribute(10, int32)));
    var lt = entry.addOperation(new BinaryOp(LOC, a, ten.getResult(), BinMode.LT));
    entry.addOperation(new BranchCondOp(LOC, lt.getResult(), thenBlock, elseBlock));

    // (return (< a 10))
    var thenTen = thenBlock.addOperation(new ConstantOp(LOC, new IntegerAttribute(10, int32)));
    var thenLt = thenBlock.addOperation(new BinaryOp(LOC, a, thenTen.getResult(), BinMode.LT));
    thenBlock.addOperation(new ReturnOp(LOC, thenLt.getResult()));

    // (return (>= a 10))
    var elseTen = elseBlock.addOperation(new ConstantOp(LOC, new IntegerAttribute(10, int32)));
    var elseGe = elseBlock.addOperation(new BinaryOp(LOC, a, elseTen.getResult(), BinMode.GE));
    elseBlock.addOperation(new ReturnOp(LOC, elseGe.getResult()));

    // bar body: (return (foo a))
    Value barA = bar.getRegion().getRegionValue(0).orElseThrow();
    var callFoo = bar.getEntryBlock().addOperation(new CallOp(LOC, "foo", List.of(barA), MaybeType.of()));
    bar.getEntryBlock().addOperation(new ReturnOp(LOC, callFoo.getOutputValue().orElseThrow()));

    // (defn main [] ...)
    FuncOp main = programOp.addOperation(
        new FuncOp(LOC, "main", FuncType.of(List.of(), TypeUniquer.uniqueInstance(new UnitType()))));
    Block mainBody = main.getEntryBlock();

    // (assert (= (bar 0) true)) and (assert (= (bar 10l) true))
    for (var arg : List.of(new IntegerAttribute(0, int32), new IntegerAttribute(10, int64))) {
      var argConst = mainBody.addOperation(new ConstantOp(LOC, arg));
      var call = mainBody.addOperation(new CallOp(LOC, "bar", List.of(argConst.getResult()), MaybeType.of()));
      var trueConst = mainBody.addOperation(new ConstantOp(LOC, true));
      var eq = mainBody.addOperation(
          new BinaryOp(LOC, call.getOutputValue().orElseThrow(), trueConst.getResult(), BinMode.EQ));
      mainBody.addOperation(new AssertOp(LOC, eq.getResult()));
    }
    mainBody.addOperation(new ReturnOp(LOC));

    return programOp;
  }

  @Test
  public void subtypedAnnotationFunctionProgramInfersAndVerifies() {
    var programOp = buildProgram();
    var solver = new HMXInference().getNewSolverInstance();
    var solved = solver.solve(ExprOrOperator.of(programOp.getOperation()));
    DgirTestUtils.saveDotExprPreInstantiation(solved.preInstantiation());
    DgirTestUtils.saveInferenceCfg("", programOp.getOperation(), solved.instantiated());
    DgirTestUtils.saveDotExpr(solved.instantiated());
    DgirTestUtils.saveDotExprScopes(solved.instantiated());
    DgirTestUtils.saveDotType(solved.type());

    var rebuilt = solved.instantiated().getUnderlyingOperation().orElseThrow();

    assertTrue(rebuilt.verify(VerifyOptions.FULL_VERIFICATION),
        "inferred program must verify");
  }
}
