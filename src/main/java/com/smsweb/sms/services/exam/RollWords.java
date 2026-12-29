package com.smsweb.sms.services.exam;

/** A roll number written in words, for desk slips. Lakh and crore, as written in India. */
public final class RollWords {
    private RollWords() {
    }

    private static final String[] HI = ("शून्य एक दो तीन चार पाँच छह सात आठ नौ "
            + "दस ग्यारह बारह तेरह चौदह पंद्रह सोलह सत्रह अठारह उन्नीस "
            + "बीस इक्कीस बाईस तेईस चौबीस पच्चीस छब्बीस सत्ताईस अट्ठाईस उनतीस "
            + "तीस इकतीस बत्तीस तैंतीस चौंतीस पैंतीस छत्तीस सैंतीस अड़तीस उनतालीस "
            + "चालीस इकतालीस बयालीस तैंतालीस चवालीस पैंतालीस छियालीस सैंतालीस अड़तालीस उनचास "
            + "पचास इक्यावन बावन तिरपन चौवन पचपन छप्पन सत्तावन अट्ठावन उनसठ "
            + "साठ इकसठ बासठ तिरसठ चौंसठ पैंसठ छियासठ सड़सठ अड़सठ उनहत्तर "
            + "सत्तर इकहत्तर बहत्तर तिहत्तर चौहत्तर पचहत्तर छिहत्तर सतहत्तर अठहत्तर उनासी "
            + "अस्सी इक्यासी बयासी तिरासी चौरासी पचासी छियासी सत्तासी अट्ठासी नवासी "
            + "नब्बे इक्यानवे बानवे तिरानवे चौरानवे पचानवे छियानवे सत्तानवे अट्ठानवे निन्यानवे").split(" ");
    private static final String[] ONES = ("Zero One Two Three Four Five Six Seven Eight Nine Ten Eleven Twelve "
            + "Thirteen Fourteen Fifteen Sixteen Seventeen Eighteen Nineteen").split(" ");
    private static final String[] TENS = "- - Twenty Thirty Forty Fifty Sixty Seventy Eighty Ninety".split(" ");

    public static String of(int number, boolean hindi) {
        if (number <= 0) {
            return hindi ? HI[0] : ONES[0];
        }
        StringBuilder out = new StringBuilder();
        int rest = number;
        rest = part(out, rest, 10_000_000, hindi ? "करोड़" : "Crore", hindi);
        rest = part(out, rest, 100_000, hindi ? "लाख" : "Lakh", hindi);
        rest = part(out, rest, 1_000, hindi ? "हज़ार" : "Thousand", hindi);
        rest = part(out, rest, 100, hindi ? "सौ" : "Hundred", hindi);
        if (rest > 0) {
            append(out, small(rest, hindi));
        }
        return out.toString();
    }

    private static int part(StringBuilder out, int number, int size, String word, boolean hindi) {
        int count = number / size;
        if (count > 0) {
            append(out, count < 100 ? small(count, hindi) : of(count, hindi));
            append(out, word);
        }
        return number % size;
    }

    private static String small(int number, boolean hindi) {
        if (hindi) {
            return HI[number];
        }
        if (number < 20) {
            return ONES[number];
        }
        return number % 10 == 0 ? TENS[number / 10] : TENS[number / 10] + " " + ONES[number % 10];
    }

    private static void append(StringBuilder out, String word) {
        if (out.length() > 0) {
            out.append(' ');
        }
        out.append(word);
    }
}
