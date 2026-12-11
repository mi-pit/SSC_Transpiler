package cz.mipit.sscc.ssc.compiler.data.ss;


import cz.mipit.sscc.args.Colors;
import cz.mipit.sscc.ssc.compiler.data.FunctionSSCData;
import cz.mipit.sscc.ssc.compiler.data.var.Pointer;
import cz.mipit.sscc.ssc.compiler.data.var.SuperstructType;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.SSCCUtil;
import cz.mipit.sscc.util.color.ConsoleColorFactory;
import org.antlr.v4.runtime.tree.ParseTree;

import java.util.Optional;

/*
 * Array<int>;                    // struct __Array_int {
 * //                             //     int *items;
 * //                             //     usize len;
 * //                             // };
 * Array<int> arr = get_array();  // struct __Array_int arr = get_array();
 * int snd = arr.[1];             // int snd = arr._items[1]
 * arr.[2] = 123;                 // arr._items[2] = 123
 */

/*
 * TODO:
 *  check assignment to len
 *  check .[] assignment to const array
 */


/**
 * Class to represent the builtin SSC type {@code array<T>}
 */
public class ArraySuperstruct extends SuperStruct {
    private static final String METHOD_ATTRIBUTES = "static __attribute__(( unused ))";

    public static final String ARRAY_SUPERSTRUCT_NAME = "array";
    private static final String DESTRUCTOR_BODY = """
            {
                void free( void * );
                free( _arr->_items );
                _arr->_items = nullptr;
            }
            """;

    private static final FunctionSSCData DESTRUCTOR_METADATA =
            new FunctionSSCData(false, false, false, false);
    private static final FunctionSSCData INDEXER_METADATA =
            new FunctionSSCData(false, false, true, false);
    private static final FunctionSSCData CONSTRUCTOR_METADATA =
            new FunctionSSCData(true, false, false, false);

    public static final String INDEXER_METHOD_NAME = "index";
    public static final String DESTRUCTOR_METHOD_NAME = "free";
    public static final String CONSTRUCTOR_METHOD_NAME = "new";

    public static final String ITEMS_FIELD_NAME = "_items";
    public static final String LEN_FIELD_NAME = "len";
    private static final String LEN_FIELD_TYPENAME_SIZE_T = "size_t";

    public ArraySuperstruct(
            final VisitorDispatcher dispatcher,
            final String type,
            final ParseTree ctx
    ) {
        super(
                typeQualifyName(type),
                ARRAY_SUPERSTRUCT_NAME + "<" + type + ">"
        );

        if (dispatcher.state.symbolTable().resolve(LEN_FIELD_TYPENAME_SIZE_T) == null) {
            throw dispatcher.getSSCLanguageException(
                    "Cannot resolve type '" + LEN_FIELD_TYPENAME_SIZE_T + "' (#include <stddef.h>)",
                    ctx
            );
        }

        setWhereDefined(WhereDefined.BUILT_IN);
        assert isDefined();

        final String selfRefParamDeclaration = emitStructSpecifier() + " *_arr";
        final SuperstructMethod destructorMethod = createDestructorMethod(
                selfRefParamDeclaration
        );
        defineMethod(destructorMethod);
        setDestructor(destructorMethod);

        final Field items = new Field(
                true,
                type,
                "*" + ITEMS_FIELD_NAME,
                ITEMS_FIELD_NAME,
                null,
                null
        );
        addField(items);

        final Field len = new Field(
                false,
                LEN_FIELD_TYPENAME_SIZE_T,
                LEN_FIELD_NAME,
                LEN_FIELD_NAME,
                null,
                null
        );
        addField(len);

        {
            final String typeSSName;
            if (type.startsWith("struct ")) {
                typeSSName = type.substring("struct ".length());
            } else {
                typeSSName = type;
            }
            final Optional<SuperStruct> itemTypeSS = dispatcher.state.getSuperstruct(typeSSName);
            final Optional<SuperstructType> ssVar = itemTypeSS
                    .map(ss -> SuperstructType.type(ss, Pointer.none()));

            final SuperstructMethod indexer = createIndexerMethod(
                    type,
                    dispatcher,
                    selfRefParamDeclaration,
                    ssVar.orElse(null)
            );
            defineMethod(indexer);
        }

        final SuperstructMethod constructor = createConstructorMethod(
                type,
                dispatcher
        );
        defineMethod(constructor);

        assert isComplete();
    }

    private SuperstructMethod createConstructorMethod(
            final String typeName,
            final VisitorDispatcher dispatcher
    ) {
        final String spec = emitStructSpecifier();
        final String header = METHOD_ATTRIBUTES + " " + spec + " "
                              + qualifyName(CONSTRUCTOR_METHOD_NAME)
                              + "( " + LEN_FIELD_TYPENAME_SIZE_T + " size )";

        final String warning;
        if (dispatcher.state.symbolTable().resolve("WarnUniversal") != null) {
            warning = String.format(
                    """
                            WarnUniversal( true, __FILE_NAME__, "%s::new", -1, -1, 0, "could not allocate memory (%%zu * %%zu bytes)", size, sizeof( %s ) )""",
                    prettyName(),
                    typeName
            );
        } else {
            warning = "(void) 0;";
            dispatcher.warn(
                    "Function 'WarnUniversal' isn't defined; array construction runtime fails will go unreported (include using: `#include <ssclib/util/errors.h>`)"
            );
        }

        final String body = String.format(
                """
                        {
                            void *calloc( %s, %s );
                            %s *_items = calloc( size, sizeof( %s ) );
                            %s _new = {
                                ._items = _items,
                                .len    = ( _items == nullptr ) ? 0 : size,
                            };
                            if ( _items == nullptr ) {
                                %s;
                            }
                            return _new;
                        }
                        """,
                LEN_FIELD_TYPENAME_SIZE_T,
                LEN_FIELD_TYPENAME_SIZE_T,
                typeName,
                typeName,
                spec,
                warning
        );

        final SuperstructMethod constructor = new SuperstructMethod(
                CONSTRUCTOR_METADATA,
                CONSTRUCTOR_METHOD_NAME,
                header,
                header + body,
                SuperstructType.variable(this, Pointer.none(), null),
                null
        );

        return constructor;
    }

    private SuperstructMethod createDestructorMethod(String selfRefParamDeclaration) {
        final String parameterTypeList = "( " + selfRefParamDeclaration + " )";
        final String destructorPrototype = METHOD_ATTRIBUTES + " void " + qualifyName(DESTRUCTOR_METHOD_NAME) + parameterTypeList;

        final SuperstructMethod destructorMethod = new SuperstructMethod(
                DESTRUCTOR_METADATA,
                DESTRUCTOR_METHOD_NAME,
                destructorPrototype,
                destructorPrototype + DESTRUCTOR_BODY,
                null,
                null
        );
        return destructorMethod;
    }

    private SuperstructMethod createIndexerMethod(
            String typeName,
            VisitorDispatcher dispatcher,
            String selfRefParamDeclaration,
            SuperstructType ssVar
    ) {
        final String indexerHeader =
                METHOD_ATTRIBUTES + " " + typeName + " *" + qualifyName(INDEXER_METHOD_NAME) +
                "( " +
                "const " + selfRefParamDeclaration + ", " +
                LEN_FIELD_TYPENAME_SIZE_T + " idx, " +
                "const char *_full_expr, int _lineno" +
                " )";

        final String indexOOBErrorMessageCall;

        if (dispatcher.state.symbolTable().resolve("WarnUniversal") != null) {
            // bin: file.ssc: func: @ LINE: #EXPRESSION: formatted %% message
            indexOOBErrorMessageCall = String.format(
                    """
                            WarnUniversal( true, __FILE_NAME__, "%s::[]", -1, -1, 0, "%s%%s%s: index %%zu out of bounds for array of length %%zu%s", _full_expr, idx, _arr->len );""",
                    prettyName(),
                    ConsoleColorFactory.COLOR_DEFAULT,
                    Colors.COLOR_ERROR,
                    ConsoleColorFactory.COLOR_DEFAULT
            );
        } else {
            indexOOBErrorMessageCall = "(void) _full_expr;";
            dispatcher.warn(
                    "Function 'WarnUniversal' isn't defined; index OOB runtime fails will go unreported (include using: `#include <ssclib/util/errors.h>`)"
            );
        }

        final String indexerDefinition = indexerHeader
                                         + String.format(
                """
                        {
                            ( void ) _lineno;
                            if ( idx >= _arr->len ) {
                                %s
                                void abort();
                                abort();
                            }
                            return _arr->_items + idx;
                        }
                        """,
                indexOOBErrorMessageCall
        );

        final SuperstructMethod indexer = new SuperstructMethod(
                INDEXER_METADATA,
                INDEXER_METHOD_NAME,
                indexerHeader,
                indexerDefinition,
                ssVar,
                null
        );
        return indexer;
    }

    public static String typeQualifyName(String typeName) {
        return "__ssc_builtin_struct_" + ARRAY_SUPERSTRUCT_NAME + "_"
               + SSCCUtil.convertTypeToIdentifierPart(typeName);
    }

    public static boolean isTypeOf(String name) {
        return ARRAY_SUPERSTRUCT_NAME.equals(name);
    }
}
