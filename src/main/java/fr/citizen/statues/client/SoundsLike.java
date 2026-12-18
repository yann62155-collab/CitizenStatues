package fr.citizen.statues.client;

import fr.citizen.statues.voice.FrenchPhonetics;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.*;

/**
 * Le modèle vocal ne connaît que les mots de son dictionnaire : un nom inventé (« Eldoria », « Valcourt »)
 * ne peut pas être reconnu tel quel. Pour chaque mot inconnu, on cherche des mots français qui se prononcent
 * pareil (« elle doria », « val cour ») : ils sont ajoutés à la grammaire, puis remplacés par le vrai nom
 * dans le texte reconnu.
 */
final class SoundsLike {
    private static Set<String> vocabulary = Set.of();
    private static Map<String, String> byKey = Map.of();
    private static Map<Integer, List<String>> keysByLength = Map.of();
    private static Path loadedFrom;
    private static final Map<String, String> CACHE = new HashMap<>();

    private SoundsLike() {}

    /** Charge le dictionnaire du modèle (graph/words.txt). Sans dictionnaire, rien n'est ajouté. */
    static synchronized void load(Path wordsFile) {
        if (wordsFile == null || wordsFile.equals(loadedFrom) || !Files.isRegularFile(wordsFile)) return;
        Set<String> words = new HashSet<>();
        Map<String, String> keys = new HashMap<>();
        try (BufferedReader in = Files.newBufferedReader(wordsFile, StandardCharsets.UTF_8)) {
            String line;
            while ((line = in.readLine()) != null) {
                int space = line.indexOf(' ');
                String word = space > 0 ? line.substring(0, space) : line.trim();
                if (word.isEmpty() || word.startsWith("<") || word.startsWith("#") || word.startsWith("[")) continue;
                word = clean(word);
                words.add(word);
                if (word.contains("'") || word.contains("-")) continue;
                String key = FrenchPhonetics.key(word);
                if (key.length() < 2) continue;
                String known = keys.get(key);
                if (known == null || word.length() < known.length()) keys.put(key, word);
            }
        } catch (IOException ex) {
            return;
        }
        Map<Integer, List<String>> byLength = new HashMap<>();
        keys.keySet().forEach(k -> byLength.computeIfAbsent(k.length(), n -> new ArrayList<>()).add(k));
        CACHE.clear();
        vocabulary = words;
        byKey = keys;
        keysByLength = byLength;
        loadedFrom = wordsFile;
    }

    static synchronized boolean loaded() {
        return !vocabulary.isEmpty();
    }

    /**
     * Pour chaque phrase contenant des mots inconnus du modèle, renvoie « phrase prononçable » -> phrase d'origine.
     */
    static synchronized Map<String, String> expand(Collection<String> phrases) {
        Map<String, String> result = new LinkedHashMap<>();
        if (vocabulary.isEmpty()) return result;
        for (String phrase : phrases) {
            List<String> out = new ArrayList<>();
            boolean changed = false, failed = false;
            for (String token : clean(phrase).split(" ")) {
                if (token.isEmpty()) continue;
                if (vocabulary.contains(token)) { out.add(token); continue; }
                int apostrophe = token.indexOf('\'');
                if (apostrophe > 0 && apostrophe < token.length() - 1) {
                    String head = token.substring(0, apostrophe + 1), tail = token.substring(apostrophe + 1);
                    if (vocabulary.contains(head) && vocabulary.contains(tail)) {
                        out.add(head); out.add(tail); changed = true; continue;
                    }
                    if (vocabulary.contains(head)) { out.add(head); token = tail; changed = true; }
                    else token = tail;
                }
                if (vocabulary.contains(token)) { out.add(token); changed = true; continue; }
                String replacement = soundAlike(token);
                if (replacement == null) { failed = true; break; }
                out.add(replacement);
                changed = true;
            }
            if (changed && !failed && !out.isEmpty()) {
                String spoken = String.join(" ", out);
                if (!spoken.equals(clean(phrase))) result.putIfAbsent(spoken, clean(phrase));
            }
        }
        return result;
    }

    /** Remplace dans un texte reconnu les phrases prononçables par les vrais noms. */
    static String restore(String recognised, Map<String, String> expansions) {
        if (recognised == null || recognised.isBlank() || expansions.isEmpty()) return recognised;
        String text = " " + clean(recognised) + " ";
        List<Map.Entry<String, String>> entries = new ArrayList<>(expansions.entrySet());
        entries.sort((a, b) -> b.getKey().length() - a.getKey().length());
        for (var e : entries) text = text.replace(" " + e.getKey() + " ", " " + e.getValue() + " ");
        return text.trim();
    }

    /** Un mot ou une suite de 2-3 mots connus qui se prononce comme le mot inconnu. */
    static String soundAlike(String word) {
        if (CACHE.containsKey(word)) return CACHE.get(word);
        String found = computeSoundAlike(word);
        if (CACHE.size() > 2_000) CACHE.clear();
        CACHE.put(word, found);
        return found;
    }

    private static String computeSoundAlike(String word) {
        String key = FrenchPhonetics.key(word);
        if (key.length() < 2) return null;
        String exact = byKey.get(key);
        if (exact != null) return exact;

        // découpage en 2 ou 3 mots connus dont les sons mis bout à bout donnent (presque) le même son
        int n = key.length();
        int maxCost = Math.max(1, n / 5);
        int[] cost = new int[n + 1], parts = new int[n + 1];
        String[] best = new String[n + 1];
        Arrays.fill(cost, Integer.MAX_VALUE);
        cost[0] = 0;
        best[0] = "";
        for (int i = 0; i < n; i++) {
            if (cost[i] == Integer.MAX_VALUE || parts[i] >= 3) continue;
            for (int j = i + 2; j <= n; j++) {
                String sound = key.substring(i, j);
                String piece = byKey.get(sound);
                int pieceCost = 0;
                if (piece == null && sound.length() >= 2) {
                    String near = nearestKey(sound, 1);
                    if (near != null) { piece = byKey.get(near); pieceCost = 1; }
                }
                if (piece == null) continue;
                int total = cost[i] + pieceCost;
                if (total > maxCost) continue;
                if (total < cost[j] || (total == cost[j] && parts[i] + 1 < parts[j])) {
                    cost[j] = total;
                    parts[j] = parts[i] + 1;
                    best[j] = best[i].isEmpty() ? piece : best[i] + " " + piece;
                }
            }
        }
        if (cost[n] != Integer.MAX_VALUE && parts[n] >= 2) return best[n];

        // sinon le mot connu au son le plus proche
        String nearest = nearestKey(key, Math.max(1, n / 4));
        return nearest == null ? null : byKey.get(nearest);
    }

    private static String nearestKey(String key, int limit) {
        String nearest = null;
        int nearestDistance = Integer.MAX_VALUE;
        for (int len = Math.max(2, key.length() - limit); len <= key.length() + limit; len++) {
            for (String candidate : keysByLength.getOrDefault(len, List.of())) {
                int d = FrenchPhonetics.distance(key, candidate);
                if (d <= limit && d < nearestDistance) {
                    nearestDistance = d;
                    nearest = candidate;
                    if (d == 0) return nearest;
                }
            }
        }
        return nearest;
    }

    static String clean(String raw) {
        if (raw == null) return "";
        return Normalizer.normalize(raw, Normalizer.Form.NFC).toLowerCase(Locale.FRENCH)
                .replace('’', '\'').replaceAll("[^\\p{L}\\p{N}' ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** Pour les tests : dictionnaire fourni directement. */
    static synchronized void useVocabulary(Collection<String> words) {
        Set<String> set = new HashSet<>();
        Map<String, String> keys = new HashMap<>();
        for (String w : words) {
            String word = clean(w);
            set.add(word);
            if (word.contains("'") || word.contains("-")) continue;
            String key = FrenchPhonetics.key(word);
            if (key.length() < 2) continue;
            String known = keys.get(key);
            if (known == null || word.length() < known.length()) keys.put(key, word);
        }
        Map<Integer, List<String>> byLength = new HashMap<>();
        keys.keySet().forEach(k -> byLength.computeIfAbsent(k.length(), n -> new ArrayList<>()).add(k));
        CACHE.clear();
        vocabulary = set;
        byKey = keys;
        keysByLength = byLength;
        loadedFrom = null;
    }
}
