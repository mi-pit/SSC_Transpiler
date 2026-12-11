package cz.mipit.sscc.util;

import cz.mipit.sscc.Main;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.SequencedSet;
import java.util.Set;
import java.util.TreeSet;

public final class Util {
    public record Pair<A, B>(A a, B b) {
    }

    public static <A, B> List<Pair<A, B>> zip(List<A> as, List<B> bs) {
        final int lenA = as.size();
        final int lenB = bs.size();

        final int len = Math.max(lenA, lenB);
        final List<Pair<A, B>> result = new ArrayList<>(len);
        for (int i = 0; i < len; ++i) {
            final A a = i < as.size() ? as.get(i) : null;
            final B b = i < bs.size() ? bs.get(i) : null;
            final Pair<A, B> pair = new Pair<>(a, b);
            result.add(pair);
        }
        return result;
    }

    public static String toTildePath(Path path) {
        final Path normalized = path.normalize();
        final Path home = Path.of(System.getProperty("user.home")).normalize();

        if (normalized.startsWith(home)) {
            final Path relative = home.relativize(normalized);
            final String relStr = relative.toString();
            return "~/" + relStr;
        }

        // Path is outside the home directory
        return normalized.toString();
    }

    public static String requireNonBlank(String string) {
        if (string.isBlank()) {
            throw new IllegalArgumentException();
        }
        return string;
    }

    public static final String INDENT = "    ";

    /// @return index where the first invalid character is
    public static OptionalInt verifyStringCanBeIdentifier(String s) {
        if (s.isEmpty()) {
            return OptionalInt.of(0);
        }

        for (int c, i = 0; i < s.length(); i++) {
            c = s.codePointAt(i);
            if (!charMayBePartOfCIdentifier(i, c))
                return OptionalInt.of(i);
        }
        return OptionalInt.empty();
    }

    public static boolean charMayBePartOfCIdentifier(int index, int c) {
        if (c > 0b0111_1111) {
            return false;
        }
        assert ((char) c) == c;
        return charMayBePartOfCIdentifier(index, (char) c);
    }

    public static boolean charMayBePartOfCIdentifier(int indexWithinIdentifier, char c) {
        return (c >= 'a' && c <= 'z') ||
               (c >= 'A' && c <= 'Z') ||
               (indexWithinIdentifier > 0 && (c >= '0' && c <= '9')) ||
               (c == '_');
    }

    public static boolean isCloseEnough(String a, String b) {
        return isCloseEnough(a, b, 0.6);
    }

    public static boolean isCloseEnough(String _got, String _tested, double similarityThreshold) {
        Main.logger.printDebug("got = " + _got + ", tested = " + _tested + ", similarityThreshold = " + similarityThreshold);

        final String got = _got.toLowerCase();
        final String tested = _tested.toLowerCase();

        final SequencedSet<Integer> got_codePoints = new TreeSet<>();
        for (final int codePoint : got.codePoints().toArray()) {
            got_codePoints.add(codePoint);
        }

        final SequencedSet<Integer> tested_codePoints = new TreeSet<>();
        for (final int codePoint : tested.codePoints().toArray()) {
            tested_codePoints.add(codePoint);
        }

        final double setSizeSimilarity = ratio(got_codePoints.size(), tested_codePoints.size());
        Main.logger.printDebug("Set size similarity: " + setSizeSimilarity * 100 + "%");

        if (setSizeSimilarity < similarityThreshold) {
            return false;
        }

        int nNotMatching = 0;
        {
            final int[] gotCharArr = got.codePoints().toArray();
            final int[] testedCharArr = tested.codePoints().toArray();

            outer:
            for (int i = 0; i < gotCharArr.length; ++i) {
                final int gotCodePoint = gotCharArr[i];

                // test letter between <index-1, index+1>

                for (int offsetFromIdx = -1; offsetFromIdx <= 1; ++offsetFromIdx) {
                    final int offsetIdx = i + offsetFromIdx;
                    if (offsetIdx >= 0 && offsetIdx < testedCharArr.length) {
                        if (gotCodePoint == testedCharArr[offsetIdx]) {
                            testedCharArr[offsetIdx] = 0;
                            continue outer;
                        }
                    }
                }

                ++nNotMatching;
            }
        }

        final double nonMatchingRatio = ratio(nNotMatching, got.length());
        final double matchingRatio = roundabout(1 - nonMatchingRatio);
        Main.logger.printDebug("Matching similarity: " + matchingRatio * 100 + "%");
        if (matchingRatio < similarityThreshold) {
            return false;
        }

        Main.logger.printDebug("Is enough");
        return true;
    }

    private static double roundabout(double d) {
        return Math.round(d * 100) / 100.;
    }

    private static boolean testedHasAtIndex(
            final int i,
            final int[] tested,
            final int codePoint
    ) {
        if (i < tested.length && i >= 0) {
            if (codePoint == tested[i]) {
                return true;
            }
        }
        return false;
    }

    private static double ratio(double a, double b) {
        final double numerator = Math.min(a, b);
        final double denominator = Math.max(a, b);
        final double ratio = numerator / Math.max(Double.MIN_VALUE, denominator);
        return ratio;
    }


    public static int getLineNumberLength(final int min, final int max) {
        return Math.max(1, Math.max(digitsOf(min), digitsOf(max)));
    }

    /// @return the number of digits a number has (0 for zero)
    public static int digitsOf(int num) {
        int ndigs = 0;
        while (num > 0) {
            num /= 10;
            ++ndigs;
        }

        return ndigs;
    }

    public static boolean isPowerOfTwo(long l) {
        return (l & (l - 1)) == 0;
    }

    public static boolean not(boolean b) {
        return !b;
    }

    private static final char ESC_V = 0x0B; /* \v */
    private static final char ESC_A = 0x07; /* \a */
    public static final Set<Character> ESCAPED_CHARS = Set.of(
            // #define ESCAPED_CHARS "\n\t\r\f\v\"\'\\\b\a"
            '\n', '\t', '\r', '\f', ESC_V, '"', '\'', '\\', '\b', ESC_A
    );

    public static String escapeString(final String old) {
        Objects.requireNonNull(old);

        final int len = old.length();
        final int cap = len * 2;
        final StringBuilder newStr = new StringBuilder(cap);

        for (int old_idx = 0, new_idx = 0; old_idx < len; ++old_idx, ++new_idx) {
            final char at = old.charAt(old_idx);

            if (!ESCAPED_CHARS.contains(at)) {
                newStr.append(at);
                continue;
            }

            newStr.append("\\");

            final String nextCh = switch (at) {
                case '\n' -> "\\n";
                case '\t' -> "\\t";
                case '\r' -> "\\r";
                case '\f' -> "\\f";
                case ESC_V -> "\\v";
                case '\b' -> "\\b";
                case ESC_A -> "\\a";

                case '\\' -> "\\";
                case '"' -> "\"";
                case '\'' -> "'";

                default -> "";
            };

            newStr.append(nextCh);
        }

        assert newStr.capacity() <= cap;

        return newStr.toString();
    }


    /// {@link Util#unescape_perl_string(String)}
    public static String unescapeString(String string) {
        return unescape_perl_string(string);
    }


    // Source - https://stackoverflow.com/a/4298836
    // Posted by tchrist, modified by community. See post 'Timeline' for change history
    // Retrieved 2026-06-08, License - CC BY-SA 4.0
    /*
     *
     * unescape_perl_string()
     *
     *      Tom Christiansen <tchrist@perl.com>
     *      Sun Nov 28 12:55:24 MST 2010
     *
     * It's completely ridiculous that there's no standard
     * unescape_java_string function.  Since I have to do the
     * damn thing myself, I might as well make it halfway useful
     * by supporting things Java was too stupid to consider in
     * strings:
     *
     *   => "?" items  are additions to Java string escapes
     *                 but normal in Java regexes
     *
     *   => "!" items  are also additions to Java regex escapes
     *
     * Standard singletons: ?\a ?\e \f \n \r \t
     *
     *      NB: \b is unsupported as backspace so it can pass-through
     *          to the regex translator untouched; I refuse to make anyone
     *          doublebackslash it as doublebackslashing is a Java idiocy
     *          I desperately wish would die out.  There are plenty of
     *          other ways to write it:
     *
     *              \cH, \12, \012, \x08 \x{8}, \u0008, \U00000008
     *
     * Octal escapes: \0 \0N \0NN \N \NN \NNN
     *    Can range up to !\777 not \377
     *
     *      TODO: add !\o{NNNNN}
     *          last Unicode is 4177777
     *          maxint is 37777777777
     *
     * Control chars: ?\cX
     *      Means: ord(X) ^ ord('@')
     *
     * Old hex escapes: \xXX
     *      unbraced must be 2 xdigits
     *
     * Perl hex escapes: !\x{XXX} braced may be 1-8 xdigits
     *       NB: proper Unicode never needs more than 6, as highest
     *           valid codepoint is 0x10FFFF, not maxint 0xFFFFFFFF
     *
     * Lame Java escape: \[IDIOT JAVA PREPROCESSOR]uXXXX must be
     *                   exactly 4 xdigits;
     *
     *       I can't write XXXX in this comment where it belongs
     *       because the damned Java Preprocessor can't mind its
     *       own business.  Idiots!
     *
     * Lame Python escape: !\UXXXXXXXX must be exactly 8 xdigits
     *
     * TODO: Perl translation escapes: \Q \U \L \E \[IDIOT JAVA PREPROCESSOR]u \l
     *       These are not so important to cover if you're passing the
     *       result to Pattern.compile(), since it handles them for you
     *       further downstream.  Hm, what about \[IDIOT JAVA PREPROCESSOR]u?
     *
     */
    private static String unescape_perl_string(String oldstr) {

        /*
         * In contrast to fixing Java's broken regex charclasses,
         * this one need be no bigger, as unescaping shrinks the string
         * here, where in the other one, it grows it.
         */

        StringBuilder newstr = new StringBuilder(oldstr.length());

        boolean saw_backslash = false;

        for (int i = 0; i < oldstr.length(); i++) {
            int cp = oldstr.codePointAt(i);
            if (oldstr.codePointAt(i) > Character.MAX_VALUE) {
                i++; /* ***WE HATES UTF-16! WE HATES IT FOREVERSES!!!*** */
            }

            if (!saw_backslash) {
                if (cp == '\\') {
                    saw_backslash = true;
                } else {
                    newstr.append(Character.toChars(cp));
                }
                continue; /* switch */
            }

            if (cp == '\\') {
                saw_backslash = false;
                newstr.append('\\');
                // changed
                //newstr.append('\\');
                continue; /* switch */
            }

            switch (cp) {
                case 'r':
                    newstr.append('\r');
                    break; /* switch */

                case 'n':
                    newstr.append('\n');
                    break; /* switch */

                case 'f':
                    newstr.append('\f');
                    break; /* switch */

                /* PASS a \b THROUGH!! */
                case 'b':
                    newstr.append("\010"); // changed
                    break; /* switch */

                case 't':
                    newstr.append('\t');
                    break; /* switch */

                case 'a':
                    newstr.append('\007');
                    break; /* switch */

                case 'e':
                    newstr.append('\033');
                    break; /* switch */

                /*
                 * A "control" character is what you get when you xor its
                 * codepoint with '@'==64.  This only makes sense for ASCII,
                 * and may not yield a "control" character after all.
                 *
                 * Strange but true: "\c{" is ";", "\c}" is "=", etc.
                 */
                case 'c': {
                    if (++i == oldstr.length()) {
                        die("trailing \\c");
                    }
                    cp = oldstr.codePointAt(i);
                    /*
                     * don't need to grok surrogates, as next line blows them up
                     */
                    if (cp > 0x7f) {
                        die("expected ASCII after \\c");
                    }
                    newstr.append(Character.toChars(cp ^ 64));
                    break; /* switch */
                }

                case '8', '9':
                    die("illegal octal digit");
                    /* NOTREACHED */

                    /*
                     * may be 0 to 2 octal digits following this one
                     * so back up one for fallthrough to next case;
                     * unread this digit and fall through to next case.
                     */
                case '1', '2', '3', '4', '5', '6', '7':
                    --i;
                    /* FALLTHROUGH */

                    /*
                     * Can have 0, 1, or 2 octal digits following a 0
                     * this permits larger values than octal 377, up to
                     * octal 777.
                     */
                case '0': {
                    if (i + 1 == oldstr.length()) {
                        /* found \0 at end of string */
                        newstr.append(Character.toChars(0));
                        break; /* switch */
                    }
                    i++;
                    int digits = 0;
                    int j;
                    for (j = 0; j <= 2; j++) {
                        if (i + j == oldstr.length()) {
                            break; /* for */
                        }
                        /* safe because will unread surrogate */
                        int ch = oldstr.charAt(i + j);
                        if (ch < '0' || ch > '7') {
                            break; /* for */
                        }
                        digits++;
                    }
                    if (digits == 0) {
                        --i;
                        newstr.append('\0');
                        break; /* switch */
                    }
                    int value = 0;
                    try {
                        value = Integer.parseInt(
                                oldstr.substring(i, i + digits), 8);
                    } catch (NumberFormatException nfe) {
                        die("invalid octal value for \\0 escape");
                    }
                    newstr.append(Character.toChars(value));
                    i += digits - 1;
                    break; /* switch */
                } /* end case '0' */

                case 'x': {
                    if (i + 2 > oldstr.length()) {
                        die("string too short for \\x escape");
                    }
                    i++;
                    boolean saw_brace = false;
                    if (oldstr.charAt(i) == '{') {
                        /* ^^^^^^ ok to ignore surrogates here */
                        i++;
                        saw_brace = true;
                    }
                    int j;
                    for (j = 0; j < 8; j++) {

                        if (!saw_brace && j == 2) {
                            break;  /* for */
                        }

                        /*
                         * ASCII test also catches surrogates
                         */
                        int ch = oldstr.charAt(i + j);
                        if (ch > 127) {
                            die("illegal non-ASCII hex digit in \\x escape");
                        }

                        if (saw_brace && ch == '}') {
                            break; /* for */
                        }

                        if (!((ch >= '0' && ch <= '9')
                              ||
                              (ch >= 'a' && ch <= 'f')
                              ||
                              (ch >= 'A' && ch <= 'F')
                        )
                        ) {
                            die(String.format("illegal hex digit #%d '%c' in \\x", ch, ch));
                        }
                    }
                    if (j == 0) {
                        die("empty braces in \\x{} escape");
                    }
                    int value = 0;
                    try {
                        value = Integer.parseInt(oldstr.substring(i, i + j), 16);
                    } catch (NumberFormatException nfe) {
                        die("invalid hex value for \\x escape");
                    }
                    newstr.append(Character.toChars(value));
                    if (saw_brace) {
                        j++;
                    }
                    i += j - 1;
                    break; /* switch */
                }

                case 'u': {
                    if (i + 4 > oldstr.length()) {
                        die("string too short for \\u escape");
                    }
                    i++;
                    int j;
                    for (j = 0; j < 4; j++) {
                        /* this also handles the surrogate issue */
                        if (oldstr.charAt(i + j) > 127) {
                            die("illegal non-ASCII hex digit in \\u escape");
                        }
                    }
                    int value = 0;
                    try {
                        value = Integer.parseInt(oldstr.substring(i, i + j), 16);
                    } catch (NumberFormatException nfe) {
                        die("invalid hex value for \\u escape");
                    }
                    newstr.append(Character.toChars(value));
                    i += j - 1;
                    break; /* switch */
                }

                case 'U': {
                    if (i + 8 > oldstr.length()) {
                        die("string too short for \\U escape");
                    }
                    i++;
                    int j;
                    for (j = 0; j < 8; j++) {
                        /* this also handles the surrogate issue */
                        if (oldstr.charAt(i + j) > 127) {
                            die("illegal non-ASCII hex digit in \\U escape");
                        }
                    }
                    int value = 0;
                    try {
                        value = Integer.parseInt(oldstr.substring(i, i + j), 16);
                    } catch (NumberFormatException nfe) {
                        die("invalid hex value for \\U escape");
                    }
                    newstr.append(Character.toChars(value));
                    i += j - 1;
                    break; /* switch */
                }

                default:
                    newstr.append('\\');
                    newstr.append(Character.toChars(cp));
                    /*
                     * say(String.format(
                     *       "DEFAULT unrecognized escape %c passed through",
                     *       cp));
                     */
                    break; /* switch */
            }
            saw_backslash = false;
        }

        /* weird to leave one at the end */
        if (saw_backslash) {
            newstr.append('\\');
        }

        return newstr.toString();
    }

    private static void die(String foa) {
        throw new IllegalArgumentException(foa);
    }
}
