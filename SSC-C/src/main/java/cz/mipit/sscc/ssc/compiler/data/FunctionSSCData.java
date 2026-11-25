package cz.mipit.sscc.ssc.compiler.data;

import antlr.ssc.SSCParser;

import java.util.List;
import java.util.Objects;

public record FunctionSSCData(
        boolean isMeta,
        boolean isPure,
        boolean isPrivate,
        boolean isPassedByCopy
) {
    public FunctionSSCData {
        if (isMeta)
            if (isPure || isPassedByCopy)
                throw new AssertionError();
    }

    public static FunctionSSCData fromContext(SSCParser.FunctionDefinitionContext ctx) {
        return fromDeclarationSpecifiers(ctx.simpleDeclaration().declarationSpecifiers().declarationSpecifier());
    }

    public static FunctionSSCData fromDeclarationSpecifiers(List<SSCParser.DeclarationSpecifierContext> declSpecsLs) {
        final List<SSCParser.SuperstructMemberDeclarationSpecifierContext> declSpecs = declSpecsLs
                .stream()
                .map(SSCParser.DeclarationSpecifierContext::superstructMemberDeclarationSpecifier)
                .filter(Objects::nonNull)
                .toList();

        boolean isMeta,
                isPure,
                isCopy,
                isPrivate = isMeta = isPure = isCopy = false;
        for (SSCParser.SuperstructMemberDeclarationSpecifierContext declSpec : declSpecs) {
            if (declSpec.Classwide() != null) {
                isMeta = true;
            } else if (declSpec.Private() != null) {
                isPrivate = true;
            } else if (declSpec.Pure() != null) {
                isPure = true;
            } else if (declSpec.CopyPass() != null) {
                isCopy = true;
            }
        }

        return new FunctionSSCData(isMeta, isPure, isPrivate, isCopy);
    }

    @Override
    public String toString() {
        return (this.isMeta() ? "" : "NOT ") +
               "meta; " +
               (this.isPure() ? "" : "NOT ") +
               "pure; " +
               (this.isPrivate() ? "" : "NOT ") +
               "private; " +
               (this.isPassedByCopy() ? "" : "NOT ") +
               "copy; ";
    }
}
