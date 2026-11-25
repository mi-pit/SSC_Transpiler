package cz.mipit.sscc.ssc.compiler.data.ss;


import cz.mipit.sscc.args.Colors;
import cz.mipit.sscc.ssc.compiler.data.FunctionSSCData;
import cz.mipit.sscc.ssc.compiler.visitors.VisitorDispatcher;
import cz.mipit.sscc.util.color.ConsoleColorFactory;

/*
 * Array<int>;                    // struct __Array_int {
 * //                             //     int *items;
 * //                             //     usize len;
 * //                             // };
 * Array<int> arr = get_array();  // struct __Array_int arr = get_array();
 * int snd = arr.[1];             // int snd = arr._items[1]
 * arr.[2] = 123;                 // arr._items[2] = 123
 */


/**
 * Class to represent the builtin SSC type {@code array<T>}
 */
public class ArraySuperstruct extends SuperStruct {
    private static final String CLASSNAME = "array";
    private static final String DESTRUCTOR_BODY = """
            {
                free( _arr->_items );
                _arr->_items = nullptr;
            }
            """;
    private static final FunctionSSCData UNIVERSAL_DESTRUCTOR_METADATA = new FunctionSSCData(
            false, false, false, false
    );

    public static final String INDEXER_METHOD_NAME = "index";
    public static final String DESTRUCTOR_METHOD_NAME = "destroy";

    public ArraySuperstruct(
            final String typeName,
            final VisitorDispatcher dispatcher
    ) {
        super(
                typeQualifyName(typeName),
                CLASSNAME + "<" + typeName + ">"
        );

        final String selfRefParamDeclaration = "struct " + name() + " *_arr";
        final String parameterTypeList = "( " + selfRefParamDeclaration + " )";
        final String destructorPrototype = "void " + qualifyName(DESTRUCTOR_METHOD_NAME) + parameterTypeList;

        final SuperstructMethod destructorMethod = new SuperstructMethod(
                UNIVERSAL_DESTRUCTOR_METADATA,
                DESTRUCTOR_METHOD_NAME,
                destructorPrototype,
                destructorPrototype + DESTRUCTOR_BODY,
                null,
                null
        );
        defineMethod(destructorMethod);
        setDestructor(destructorMethod);

        final String itemsFieldName = "_items";
        final Field items = new Field(
                true,
                typeName,
                "*" + itemsFieldName,
                itemsFieldName
        );

        final String lenFieldName = "len";
        final Field len = new Field(
                false,
                "size_t",
                lenFieldName,
                lenFieldName
        );

        final String indexerHeader =
                typeName + " *" + qualifyName(INDEXER_METHOD_NAME)
                + "( " + selfRefParamDeclaration + ", size_t idx, const char *_full_expr, int _lineno )";

        final String indexOOBErrorMessageCall;

        if (dispatcher.state.symbolTable().resolve("WarnUniversal") != null) {
            // working-file: working-file.ssc: main: @ 8: Assertion error: false:
            indexOOBErrorMessageCall = String.format(
                    """
                            WarnUniversal( true, __FILE_NAME__, "array<%s>::[]", -1, -1, 0, "%s%%s%s: index %%zu out of bounds for array of length %%zu%s", _full_expr, idx, _arr->len );""",
                    typeName, ConsoleColorFactory.COLOR_DEFAULT, Colors.COLOR_ERROR, ConsoleColorFactory.COLOR_DEFAULT
            );
        } else {
            indexOOBErrorMessageCall = "(void) _full_expr;";

            dispatcher.warn(
                    "Function 'WarnUniversal' isn't defined; index OOB fails will go unreported (include using: `#include <ssclib/util/errors.h>`)"
            );
        }
        final String indexerDefinition = indexerHeader + String.format(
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
                new FunctionSSCData(false, false, true, false),
                INDEXER_METHOD_NAME,
                indexerHeader,
                indexerDefinition,
                null, // todo
                null
        );
        defineMethod(indexer);

        addField(items);
        addField(len);
    }

    public static String typeQualifyName(String typeName) {
        return "__ssc_builtin_struct_" + CLASSNAME + "_" + typeName;
    }

    public static boolean isTypeOf(String name) {
        return CLASSNAME.equals(name);
    }
}
