package net.wwnpq.multitab.gui;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class CountryFlagTest {
    @Test
    void everySupportedCountryHasItsOwnTile() throws Exception {
        var countries = new HashSet<>(List.of(Locale.getISOCountries()));
        countries.addAll(List.of("EU", "XK"));
        var sheets = new HashMap<String, BufferedImage>();
        var tiles = new HashSet<CountryFlag>();
        for (String country : countries) {
            var flag = CountryFlag.get(country);
            assertNotNull(flag, country);
            assertTrue(tiles.add(flag), country);
            String path = "/assets/multitab/" + flag.sheet().getPath();
            var sheet = sheets.get(path);
            if (sheet == null) {
                try (var input = CountryFlagTest.class.getResourceAsStream(path)) {
                    sheet = ImageIO.read(Objects.requireNonNull(input, path));
                }
                sheets.put(path, sheet);
            }
            assertEquals(sheet.getWidth(), flag.sheetWidth(), country);
            assertEquals(24, sheet.getHeight(), country);
            assertEquals(0, flag.u() % 32, country);
            assertTrue(flag.u() >= 0 && flag.u() + 32 <= sheet.getWidth(), country);
        }
        assertEquals(countries.size(), sheets.values().stream().mapToInt(sheet -> sheet.getWidth() / 32).sum());
    }

    @Test
    void unknownCountryHasNoFlag() {
        assertNull(CountryFlag.get(""));
        assertNull(CountryFlag.get("ZZ"));
    }
}
