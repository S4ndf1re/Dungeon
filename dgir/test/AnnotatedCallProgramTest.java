import static dgir.dialect.arith.ArithOps.BinaryOp;
import static dgir.dialect.arith.ArithOps.ConstantOp;
import static dgir.dialect.arith.ArithAttrs.BinModeAttr.BinMode;
import static dgir.dialect.builtin.BuiltinAttrs.IntegerAttribute;
import static dgir.dialect.builtin.BuiltinOps.ProgramOp;
import static dgir.dialect.builtin.BuiltinTypes.IntegerT;
import static dgir.dialect.cf.CfOps.AssertOp;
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
import dgir.core.ir.types.builtin.systemf.SystemFInference;
import dgir.core.ir.types.compatibility.ConverterRegistry;
import dgir.core.ir.types.compatibility.ExprOrOperator;
import dgir.dialect.arith.ArithSystemFConversion;
import dgir.dialect.builtin.BuiltinSystemFConversion;
import dgir.dialect.builtin.BuiltinTypes.UnitType;
import dgir.dialect.cf.CfSystemFConversion;
import dgir.dialect.func.FuncSystemFConversion;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reconstructs the dsl {@code annotated-function-call-test}
 * ({@code annotated_call.dg}):
 *
 * <pre>
 * (defn abc [a] (return a))
 * (defn main []
 *   (assert (= (abc : [int32] 10) 10))
 *   (assert (= (abc : [int64] 10l) 10l)))
 * </pre>
 *
 * {@code abc} is unannotated and instantiated explicitly through the call's
 * {@code type_params} with {@code int32} and {@code int64}.
 */
public class AnnotatedCallProgramTest {
  private static final Location LOC = Location.UNKNOWN;

  @BeforeAll
  public static void setup() {
    ConverterRegistry.registerDialect(SystemFInference.class);
    Dialect.registerAllDialects();
    FuncSystemFConversion.registerBuiltinSystemFConversion();
    BuiltinSystemFConversion.registerBuiltinSystemFConversion();
    ArithSystemFConversion.registerBuiltinSystemFConversion();
    CfSystemFConversion.registerBuiltinSystemFConversion();
  }

  private static ProgramOp buildProgram() {
    ProgramOp programOp = new ProgramOp(LOC);
    var int32 = IntegerT.INT32();
    var int64 = IntegerT.INT64();

    // (defn abc [a] (return a))
    FuncOp abc = programOp.addOperation(
        new FuncOp(LOC, "abc", FuncType.of(List.of(MaybeType.of()), MaybeType.of())));
    Value a = abc.getRegion().getRegionValue(0).orElseThrow();
    abc.getEntryBlock().addOperation(new ReturnOp(LOC, a));

    // (defn main [] ...)
    FuncOp main = programOp.addOperation(
        new FuncOp(LOC, "main", FuncType.of(List.of(), TypeUniquer.uniqueInstance(new UnitType()))));
    Block mainBody = main.getEntryBlock();

    // (assert (= (abc : [int32] 10) 10)) and (assert (= (abc : [int64] 10l) 10l))
    for (var width : List.of(int32, int64)) {
      var arg = mainBody.addOperation(new ConstantOp(LOC, new IntegerAttribute(10, width)));
      List<Optional<Type>> typeParams = List.of(Optional.of(width));
      var call = mainBody.addOperation(
          new CallOp(LOC, "abc", List.of(arg.getResult()), typeParams, MaybeType.of()));
      var expected = mainBody.addOperation(new ConstantOp(LOC, new IntegerAttribute(10, width)));
      var eq = mainBody.addOperation(
          new BinaryOp(LOC, call.getOutputValue().orElseThrow(), expected.getResult(), BinMode.EQ));
      mainBody.addOperation(new AssertOp(LOC, eq.getResult()));
    }
    mainBody.addOperation(new ReturnOp(LOC));

    return programOp;
  }

  @Test
  public void annotatedCallProgramInfersAndVerifies() {
    var programOp = buildProgram();
    var solver = new SystemFInference().getNewSolverInstance();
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
