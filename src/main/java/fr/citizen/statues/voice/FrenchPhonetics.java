package fr.citizen.statues.voice;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Normalisation et clé phonétique française simplifiée, partagées par le serveur (compréhension)
 * et le client (préparation de la reconnaissance) : deux mots qui se prononcent pareil ont la même clé.
 */
public final class FrenchPhonetics {
    private FrenchPhonetics() {}

    /** Minuscules, sans accents ni ponctuation, espaces simples. */
    public static String normalize(String value) {
        if (value == null) return "";
        String decomposed = Normalizer.normalize(value.toLowerCase(Locale.FRENCH), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "")
                .replace("œ", "oe").replace("æ", "ae")
                .replace("[unk]", " ")
                .replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** Clé phonétique d'un mot (accents et ponctuation ignorés). */
    public static String key(String word) {
        String w = normalize(word).replace(" ", "");
        w = w.replaceAll("[^a-z]", "");
        if (w.isEmpty()) return w;
        w = w.replace("eaux", "o").replace("eau", "o").replace("aux", "o").replace("au", "o")
                .replace("ph", "f").replace("qu", "k").replace("ck", "k").replace("gu", "g")
                .replace("sch", "x").replace("ch", "x").replace("sh", "x")
                .replace("ge", "je").replace("gi", "ji").replace("gy", "ji")
                .replace("ce", "se").replace("ci", "si").replace("cy", "si")
                .replace("c", "k").replace("w", "v").replace("z", "s").replace("y", "i")
                .replace("ain", "in").replace("ein", "in").replace("aim", "in").replace("im", "in")
                .replace("um", "in").replace("un", "in")
                .replace("ai", "e").replace("ei", "e")
                .replace("an", "A").replace("am", "A").replace("en", "A").replace("em", "A")
                .replace("on", "O").replace("om", "O")
                .replace("ou", "u").replace("oi", "Wa")
                .replace("h", "");
        // terminaisons muettes
        w = w.replaceAll("(er|ez|et|es|e|s|t|d|x|p)$", "");
        if (w.endsWith("e") && w.length() > 1) w = w.substring(0, w.length() - 1);
        // lettres doublées
        StringBuilder out = new StringBuilder();
        for (char c : w.toCharArray()) {
            if (out.length() == 0 || out.charAt(out.length() - 1) != c) out.append(c);
        }
        return out.toString();
    }

    /** Distance d'édition (avec transpositions de lettres voisines). */
    public static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1], prev2 = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    cur[j] = Math.min(cur[j], prev2[j - 2] + 1);
                }
            }
            int[] t = prev2; prev2 = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }

    /** Similarité 0..1 à partir de la distance d'édition. */
    public static double similarity(String a, String b) {
        int max = Math.max(a.length(), b.length());
        return max == 0 ? 1 : 1.0 - (double) distance(a, b) / max;
    }
}
