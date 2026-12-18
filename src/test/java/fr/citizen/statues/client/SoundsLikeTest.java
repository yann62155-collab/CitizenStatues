package fr.citizen.statues.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SoundsLikeTest {
    @BeforeEach void vocabulary() {
        SoundsLike.useVocabulary(List.of("le", "la", "de", "du", "place", "marché", "port", "château", "royal",
                "elle", "dort", "dore", "riz", "ria", "val", "cour", "court", "taverne", "dragon", "mine", "a",
                "l'", "auberge", "nord", "porte"));
    }

    @Test void knownPhrasesAreLeftAlone() {
        assertTrue(SoundsLike.expand(List.of("place du marché", "château royal")).isEmpty());
    }

    @Test void inventedNamesGetSpeakableVariants() {
        Map<String, String> e = SoundsLike.expand(List.of("eldoria", "port de valcourt"));
        assertEquals("eldoria", e.get(e.keySet().stream().filter(k -> k.startsWith("elle")).findFirst().orElseThrow()));
        assertTrue(e.containsValue("port de valcourt"), e.toString());
        String spoken = e.entrySet().stream().filter(x -> x.getValue().equals("port de valcourt")).findFirst().orElseThrow().getKey();
        assertTrue(spoken.startsWith("port de val"), spoken);
    }

    @Test void recognisedTextIsRestored() {
        Map<String, String> e = SoundsLike.expand(List.of("eldoria"));
        String spoken = e.keySet().iterator().next();
        assertEquals("je veux aller à eldoria", SoundsLike.restore("je veux aller à " + spoken, e));
    }

    @Test void apostrophesAreSplit() {
        assertTrue(SoundsLike.expand(List.of("l'auberge")).containsValue("l'auberge"));
    }
}
