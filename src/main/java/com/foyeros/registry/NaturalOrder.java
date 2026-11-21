package com.foyeros.registry;

import java.util.Comparator;

/**
 * Sorts labels the way people expect: "2B" before "10A", not after it. Runs of digits are compared by
 * their number, everything else letter by letter ignoring case.
 */
final class NaturalOrder implements Comparator<String> {

    static final Comparator<String> INSTANCE = new NaturalOrder();

    private NaturalOrder() {
    }

    @Override
    public int compare(String a, String b) {
        int i = 0;
        int j = 0;
        while (i < a.length() && j < b.length()) {
            char ca = a.charAt(i);
            char cb = b.charAt(j);
            if (Character.isDigit(ca) && Character.isDigit(cb)) {
                int startA = i;
                int startB = j;
                while (i < a.length() && Character.isDigit(a.charAt(i))) {
                    i++;
                }
                while (j < b.length() && Character.isDigit(b.charAt(j))) {
                    j++;
                }
                String numberA = stripLeadingZeros(a.substring(startA, i));
                String numberB = stripLeadingZeros(b.substring(startB, j));
                int result = Integer.compare(numberA.length(), numberB.length()); // longer number is bigger
                if (result == 0) {
                    result = numberA.compareTo(numberB);
                }
                if (result != 0) {
                    return result;
                }
            } else {
                int result = Character.compare(Character.toLowerCase(ca), Character.toLowerCase(cb));
                if (result != 0) {
                    return result;
                }
                i++;
                j++;
            }
        }
        return Integer.compare(a.length() - i, b.length() - j);
    }

    private static String stripLeadingZeros(String digits) {
        int k = 0;
        while (k < digits.length() - 1 && digits.charAt(k) == '0') {
            k++;
        }
        return digits.substring(k);
    }
}
