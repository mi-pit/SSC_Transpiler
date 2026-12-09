package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import cz.mipit.sscc.ssc.compiler.data.FunctionSSCData;
import cz.mipit.sscc.ssc.compiler.data.ss.SuperStruct;
import cz.mipit.sscc.ssc.compiler.data.var.LambdaVariable;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructType;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.Disableable;
import cz.mipit.sscc.util.collection.Enumerated;
import cz.mipit.sscc.util.collection.Enumerator;
import org.antlr.v4.runtime.tree.ParseTree;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

public class ParameterTypeListConvertor extends Convertor<SSCParser.ParameterTypeListContext> {
    public ParameterTypeListConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.ParameterTypeListContext.class);
    }

    // parameterTypeList
    //    : parameterList (',' '...')?
    //    | '...'
    @Override
    public TypedExpression convert(SSCParser.ParameterTypeListContext ctx) {
        if (!dispatcher.parameterTypeListShouldBeInjected(ctx)) {
            return dispatcher.visitSuper(ctx);
        }
        dispatcher.removeParameterTypeListFromInjectionSet(ctx);

        final Optional<Disableable<FunctionSSCData>> optSSCFuncData = dispatcher.state.getCurrentFunctionSSCData();
        if (dispatcher.getCurrentFunctionName() == null || optSSCFuncData.isEmpty()) {
            return dispatcher.visitSuper(ctx);
        }
        final Disableable<FunctionSSCData> currentFunctionSSCData = optSSCFuncData.get();

        final Optional<SuperStruct> maybeCurrentSuperstruct = dispatcher.state.currentSuperstruct();
        if (maybeCurrentSuperstruct.isEmpty()) {
            return dispatcher.visitSuper(ctx);
        }
        final SuperStruct superstruct = maybeCurrentSuperstruct.get();

        if (currentFunctionSSCData.item().isMeta()) {
            return dispatcher.visitSuper(ctx);
        }

        final List<String> parameterListList = new ArrayList<>();

        if (currentFunctionSSCData.isEnabled()) {
            final String selfRef = constructAndRegisterSelfReferenceVariable(
                    superstruct,
                    ctx,
                    currentFunctionSSCData.item()
            );
            parameterListList.add(selfRef);

            /* ensures that in cases where declaration has nested parameter-type-lists,
             * only the first one gets the self-reference variable injected
             */
            currentFunctionSSCData.disable();
        }

        // parameterDeclaration (',' parameterDeclaration)*
        final List<SSCParser.ParameterDeclarationContext> parameterDeclaration = ctx.parameterList().parameterDeclaration();
        for (final Enumerated<SSCParser.ParameterDeclarationContext> iParam : Enumerator.of(parameterDeclaration)) {
            if ("void".equals(dispatcher.getLiteral(iParam.item()))) {
                if (iParam.index() != 0) {
                    throw dispatcher.getSSCLanguageException(
                            "Void parameter", iParam.item()
                    );
                }
                continue;
            }

            final String s = dispatcher.visit(iParam.item()).expression();

            // parameterDeclaration may be empty for the first context if there are no parameters
            if (s.isBlank()) {
                if (iParam.index() != 0) {
                    throw dispatcher.getSSCLanguageException(
                            "Blank parameter", iParam.item()
                    );
                }
                break;
            }

            parameterListList.add(s);
        }

        if (ctx.Ellipsis() != null) {
            parameterListList.add(dispatcher.visit(ctx.Ellipsis()).expression());
        }

        assert parameterListList.stream().noneMatch(String::isBlank);

        if (parameterListList.isEmpty()) {
            parameterListList.add("void");
        }

        return TypedExpression.nonSuperstruct(String.join(", ", parameterListList));
    }


    private String constructAndRegisterSelfReferenceVariable(
            final SuperStruct superstruct,
            final ParseTree ctx,
            final FunctionSSCData functionData
    ) {
        final List<Pointer> ptrs = functionData.isPassedByCopy()
                ? Pointer.none()
                : Pointer.oneConst();
        final SuperstructType selfReferenceVariable = SuperstructType.variable(
                superstruct,
                ptrs,
                "this"
        );

        final boolean isConst = functionData.isPure() || functionData.isPassedByCopy();

        final LambdaVariable selfReferenceLiteral = new LambdaVariable("this", ptrs) {
            @Override
            public String getDeclarationForLambda(boolean removeConst, String newIdentifier) {
                final String constP = removeConst ? "" : "const ";
                final String constS = isConst ? "const " : "";
                return constS + "struct " + superstruct.name() + " *" + constP + newIdentifier;
            }

            @Override
            public boolean isCompound() {
                return true;
            }
        };
        dispatcher.state.addSuperstructVariable(selfReferenceVariable, ctx);
        dispatcher.state.addVariable(selfReferenceLiteral, ctx);

        final StringBuilder selfReference = new StringBuilder();
        if (isConst) {
            selfReference.append("const ");
        }
        selfReference
                .append("struct ")
                .append(superstruct.name())
                .append(ptrs.stream().map(Pointer::toCString).collect(Collectors.joining(" ", " ", " ")))
                .append("this");

        return selfReference.toString();
    }
}
