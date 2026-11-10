package cz.mipit.sscc.util;

public enum ExitValue {
    SUCCESS /* = 0 */,
    INVALID_ARGUMENTS,
    LIBRARY_NOT_FOUND,
    TRANSPILATION_FAIL,
    C_COMPILATION_FAIL,

    // Any unexpected runtime exception
    INTERNAL_ERROR,

    IO_EXCEPTION,
    ;

    public boolean isSuccess() {
        return this == SUCCESS;
    }

    public boolean isFailure() {
        return !isSuccess();
    }


    public String humanReadable() {
        return name()
                .replaceAll("_", " ")
                .toLowerCase();
    }
}
