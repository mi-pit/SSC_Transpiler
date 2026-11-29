package cz.mipit.sscc.ssc.compiler.visitors.convertors;

import antlr.ssc.SSCParser;
import antlr.ssc.Symbol;
import antlr.ssc.TypeClassification;
import cz.mipit.sscc.Main;
import cz.mipit.sscc.ssc.compiler.visitors.TypedExpression;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import org.antlr.v4.runtime.ParserRuleContext;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static java.lang.System.lineSeparator;


public class FlagsConvertor extends Convertor<SSCParser.FlagsSpecifierContext> {
    private static final long MAXIMUM_FLAG_VALUE = 0b1000000000000000_0000000000000000_0000000000000000_0000000000000000L;

    private record PossibleEnumType(String pre, String post) {
        String toCType(int bitsNeeded) {
            return pre + bitsNeeded + post;
        }
    }

    private static final int[] POSSIBLE_BIT_VALUES = {
            8, 16, 32, 64
    };

    private static final String[] POSSIBLE_INTEGER_INITIALIZERS = {
            "0", "0u",
            "0l", "0ul",
            "0ll", "0ull",
    };

    private static final PossibleEnumType FROM_SSCLIB_TYPES = new PossibleEnumType("u", "");
    private static final List<PossibleEnumType> POSSIBLE_ENUM_TYPES = List.of(
            FROM_SSCLIB_TYPES,
            new PossibleEnumType("uint", "_t"),
            new PossibleEnumType("uint_least", "_t")
    );

    private boolean hasIncludedTypes = false;

    public FlagsConvertor(VisitorDispatcher dispatcher) {
        super(dispatcher, SSCParser.FlagsSpecifierContext.class);
    }

    @Override
    public TypedExpression convert(SSCParser.FlagsSpecifierContext ctx) {
        if (ctx.flagsInitializerList() == null) {
            return dispatcher.visitSuper(ctx);
        }

        final String identifier = ctx.Identifier() == null ? "" : dispatcher.visit(ctx.Identifier()).expression();
        final var valuesListCtx = ctx.flagsInitializerList();

        final Map<String, Long> valuesMap = new TreeMap<>();
        final long maxFlagValue = getMaxFlagValue(ctx, valuesListCtx, valuesMap);

        final String usedType;
        if (ctx.typeName() == null) {
            final int bitsNeeded =
                    maxFlagValue < Math.pow(2, 8) ? 8
                            : maxFlagValue < Math.pow(2, 16) ? 16
                            : maxFlagValue < Math.pow(2, 32) ? 32
                            : 64;

            usedType = getDesiredType(bitsNeeded);
        } else {
            final SSCParser.TypeNameContext typeNameCtx = ctx.typeName();
            usedType = dispatcher.visit(typeNameCtx).expression();
        }

        final StringBuilder valuesString = new StringBuilder();
        for (final Map.Entry<String, Long> entry : valuesMap.entrySet()) {
            valuesString
                    .append(SSCCUtil.Text.INDENT)
                    .append(entry.getKey())
                    .append(" = 0x")
                    .append(Long.toHexString(entry.getValue()))
                    .append(",")
                    .append(lineSeparator());
        }

        return TypedExpression.nonSuperstruct("enum " + identifier + " : " + usedType + " {\n" + valuesString + "}");
    }

    private String getDesiredType(final int bitsNeeded) {
        for (final PossibleEnumType possibleEnumType : POSSIBLE_ENUM_TYPES) {
            final String desiredType = possibleEnumType.toCType(bitsNeeded);
            if (dispatcher.state.symbolTable().resolve(desiredType) != null) {
                return desiredType;
            }
        }

        if (!hasIncludedTypes) {
            Main.logger.printDebug("Adding ssclib types.h include");
            dispatcher.externalDeclarations.before().add(
                    "#include <ssclib/headers/core/types.h>"
            );
            hasIncludedTypes = true;
        }

        final Symbol globalScope = dispatcher.state.symbolTable().getGlobalScope();

        final String finalType = FROM_SSCLIB_TYPES.toCType(bitsNeeded);

        final HashSet<TypeClassification> typeSpecifierSet = new HashSet<>();
        typeSpecifierSet.add(TypeClassification.TypeSpecifier_);

        for (final int bits : POSSIBLE_BIT_VALUES) {
            final Symbol uInt = new Symbol();
            uInt.setClassification(typeSpecifierSet);

            uInt.setName(FROM_SSCLIB_TYPES.toCType(bits));

            dispatcher.state.symbolTable().defineInScope(globalScope, uInt);
        }

        return finalType;
    }

    private long getMaxFlagValue(
            final SSCParser.FlagsSpecifierContext flagsetCtx,
            final SSCParser.FlagsInitializerListContext valuesListCtx,
            final Map<String, Long> valuesMap
    ) {
        long maxValue = 0;
        long nextValue = 1;
        boolean hasNextValue = true;

        final List<SSCParser.FlagsInitializerContext> initializers = valuesListCtx.flagsInitializer();
        for (int i = 0; i < initializers.size(); i++) {
            final SSCParser.FlagsInitializerContext initializer = initializers.get(i);
            final String currentFlagIdentifier = dispatcher.visit(initializer.Identifier().getFirst()).expression();
            final List<String> assignedIdentifiers = initializer
                    .Identifier()
                    .stream()
                    .skip(1)
                    .map(dispatcher::visit)
                    .map(TypedExpression::expression)
                    .toList();

            final long currValue;
            if (!assignedIdentifiers.isEmpty()) {
                currValue = getFlagValue(valuesMap, assignedIdentifiers, initializer);
            } else if (initializer.IntegerConstant() != null) {
                currValue = getFlagValueZero(initializer);
                assert currValue == 0;
            } else {
                assert SSCCUtil.Maths.isPowerOfTwo(nextValue);
                assert initializer.Assign() == null;

                if (!hasNextValue) {
                    throw dispatcher.getSSCCallbackException(
                            "Too many unique flags in flag set"
                            + (flagsetCtx.Identifier() != null ? " '" + dispatcher.visit(flagsetCtx.Identifier()) + "'" : "")
                            + " (flag '"
                            + dispatcher.visit(initializers.get(i - 1).Identifier().getFirst())
                            + "' has the maximum value of "
                            + valueToPowerOfTwo(maxValue)
                            + ")",
                            initializer,
                            initializers.get(i - 1)
                    );
                }

                currValue = nextValue;
                if (nextValue == MAXIMUM_FLAG_VALUE) {
                    hasNextValue = false;
                }
                nextValue *= 2;
            }

            if (valuesMap.put(currentFlagIdentifier, currValue) != null) {
                throw dispatcher.getSSCLanguageException("Duplicate identifier in flags specifier", initializer);
            }

            maxValue = Math.max(maxValue, currValue);
        }
        return maxValue;
    }

    private static String valueToPowerOfTwo(final long maxValue) {
        final String asString = Long.toBinaryString(maxValue);
        return "2 ^ " + asString.length();
    }

    private long getFlagValueZero(SSCParser.FlagsInitializerContext initializer) {
        final String string = dispatcher
                .visit(initializer.IntegerConstant())
                .expression()
                .toLowerCase();
        for (String value : POSSIBLE_INTEGER_INITIALIZERS) {
            if (string.equals(value)) {
                return 0;
            }
        }

        throw dispatcher.getSSCLanguageException(
                "Value of a flags initializer must be one of: "
                + Arrays.stream(POSSIBLE_INTEGER_INITIALIZERS)
                        .map(s -> "'" + s + "'")
                        .collect(Collectors.joining(", ")),
                initializer
        );
    }

    private long getFlagValue(
            final Map<String, Long> valuesMap,
            final List<String> identifiers,
            final ParserRuleContext ctx
    ) {
        long total = 0;
        for (final String identifier : identifiers) {
            final Long value = valuesMap.get(identifier);
            if (value == null) {
                throw dispatcher.getSSCLanguageException(
                        "Flags may only be initialized with values from the same set", ctx
                );
            }
            total |= value;
        }
        return total;
    }
}
