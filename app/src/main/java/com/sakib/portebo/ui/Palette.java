package com.sakib.portebo.ui;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Fix 52 stage 1: Pure data model for the 20 theme palettes (15 RAMP + 5 ROLE).
 * Palette names are intentionally kept in English and are not translated.
 */
public final class Palette {

    public enum Kind {
        RAMP,
        ROLE
    }

    @NonNull
    public final String id;
    @NonNull
    public final String name;
    @NonNull
    public final Kind kind;
    @NonNull
    private final int[] stops;
    @NonNull
    private final Map<String, Integer> namedColors;

    private Palette(
            @NonNull String id,
            @NonNull String name,
            @NonNull Kind kind,
            @NonNull int[] stops,
            @NonNull Map<String, Integer> namedColors
    ) {
        this.id = id;
        this.name = name;
        this.kind = kind;
        this.stops = stops;
        this.namedColors = Collections.unmodifiableMap(new LinkedHashMap<>(namedColors));
    }

    public static Palette ramp(@NonNull String id, @NonNull String name, @ColorInt int... stops) {
        if (stops.length != 6) {
            throw new IllegalArgumentException("RAMP palette requires exactly 6 stops: " + id);
        }
        int[] copy = new int[stops.length];
        System.arraycopy(stops, 0, copy, 0, stops.length);
        return new Palette(id, name, Kind.RAMP, copy, Collections.<String, Integer>emptyMap());
    }

    public static Palette role(
            @NonNull String id,
            @NonNull String name,
            @NonNull Map<String, Integer> namedColors
    ) {
        int[] copy = new int[namedColors.size()];
        int i = 0;
        for (Integer value : namedColors.values()) {
            copy[i++] = value != null ? value : 0xFF000000;
        }
        return new Palette(id, name, Kind.ROLE, copy, namedColors);
    }

    @NonNull
    public int[] getStops() {
        int[] copy = new int[stops.length];
        System.arraycopy(stops, 0, copy, 0, stops.length);
        return copy;
    }

    @ColorInt
    public int getStop(int index) {
        return stops[index];
    }

    @NonNull
    public Map<String, Integer> getNamedColors() {
        return namedColors;
    }

    @Nullable
    public Integer getNamedColor(@NonNull String roleName) {
        return namedColors.get(roleName);
    }

    @NonNull
    public static final List<Palette> ALL = buildAll();

    @Nullable
    public static Palette byId(@Nullable String id) {
        if (id == null) return null;
        for (Palette p : ALL) {
            if (p.id.equals(id)) return p;
        }
        return null;
    }

    private static Map<String, Integer> mapOf(Object... kv) {
        LinkedHashMap<String, Integer> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            map.put((String) kv[i], (Integer) kv[i + 1]);
        }
        return map;
    }

    private static List<Palette> buildAll() {
        List<Palette> list = new ArrayList<>(20);

        // 15 RAMP palettes (6 stops each, darkest to lightest)
        list.add(ramp("midnight_emerald", "Midnight Emerald",
                0xFF071D16, 0xFF0E3B2E, 0xFF174D38, 0xFF2E7D5B, 0xFF5EBE97, 0xFFD6F7E8));
        list.add(ramp("sunset_coral", "Sunset Coral",
                0xFF351016, 0xFFA52E36, 0xFFE25454, 0xFFFF806A, 0xFFFFB29D, 0xFFFFE5DE));
        list.add(ramp("arctic_ice", "Arctic Ice",
                0xFF0B2A3D, 0xFF104E6F, 0xFF1E7EA0, 0xFF4DB6D6, 0xFFA9E4F7, 0xFFE6F8FF));
        list.add(ramp("royal_sapphire", "Royal Sapphire",
                0xFF091747, 0xFF0D2C8E, 0xFF1746A2, 0xFF3B82F6, 0xFF7DB2FF, 0xFFE6F0FF));
        list.add(ramp("champagne_gold", "Champagne Gold",
                0xFF2E1A05, 0xFF5C3311, 0xFFA66B2E, 0xFFD1A450, 0xFFF2D7A4, 0xFFFFF5E1));
        list.add(ramp("dusty_rose", "Dusty Rose",
                0xFF381A27, 0xFF6E2D40, 0xFF98546D, 0xFFC27C92, 0xFFE7A9BA, 0xFFF7E4E9));
        list.add(ramp("cyber_lime", "Cyber Lime",
                0xFF0B1405, 0xFF1F3D0D, 0xFF4A7C0E, 0xFF8FD728, 0xFFC7F45B, 0xFFEAFED6));
        list.add(ramp("teal_ocean", "Teal Ocean",
                0xFF062C30, 0xFF0B6B6E, 0xFF0FA3A8, 0xFF2ED4C7, 0xFF82ECE4, 0xFFD9FAF6));
        list.add(ramp("amethyst", "Amethyst",
                0xFF24103D, 0xFF4B1E7A, 0xFF7038A5, 0xFFA56DE2, 0xFFD6B6F5, 0xFFF3E8FF));
        list.add(ramp("burnt_copper", "Burnt Copper",
                0xFF3B1F0E, 0xFF6A2E14, 0xFFA14E22, 0xFFD2693C, 0xFFE8A067, 0xFFFCE9D8));
        list.add(ramp("smoky_lavender", "Smoky Lavender",
                0xFF17151C, 0xFF292531, 0xFF45404F, 0xFF716879, 0xFFAAA2B3, 0xFFE2DDE7));
        list.add(ramp("warm_mocha", "Warm Mocha",
                0xFF211B1A, 0xFF382A28, 0xFF60433D, 0xFF916B60, 0xFFC1A094, 0xFFE8D8CE));
        list.add(ramp("forest_olive", "Forest & Olive",
                0xFF17251F, 0xFF344B3A, 0xFF65745A, 0xFFA6A078, 0xFFD6C99A, 0xFFF1EBDD));
        list.add(ramp("midnight_slate", "Midnight Slate",
                0xFF111522, 0xFF1E263B, 0xFF303D59, 0xFF536684, 0xFF98A9C4, 0xFFDCE3EF));
        list.add(ramp("burgundy_rose", "Burgundy Rose",
                0xFF1D1015, 0xFF421B29, 0xFF702B40, 0xFFA64C61, 0xFFD28B96, 0xFFF1DDE0));

        // 5 ROLE palettes (named colors, light-based)
        list.add(role("ocean_breeze", "Ocean Breeze", mapOf(
                "primary", 0xFF0B3D91,
                "secondary", 0xFF3BA7F2,
                "tertiary", 0xFF7FE7D6,
                "background", 0xFFE8F6FF
        )));
        list.add(role("apple_modern", "Apple Modern", mapOf(
                "background", 0xFFF5F5F7,
                "text", 0xFF1D1D1F,
                "neutral", 0xFFAAAAAA,
                "accent", 0xFF007AFF
        )));
        list.add(role("vibrant_sunset", "Vibrant Sunset", mapOf(
                "primary", 0xFF4D3A4D,
                "secondary", 0xFFBE5CA9,
                "tertiary", 0xFFD59CC5,
                "background", 0xFFEADADA
        )));
        list.add(role("midnight_neon", "Midnight Neon", mapOf(
                "primary", 0xFF0F172A,
                "secondary", 0xFF7C3AED,
                "accent", 0xFF22D3EE,
                "tertiary", 0xFFA78BFA,
                "background", 0xFFEDE9FE
        )));
        list.add(role("earthy_minimal", "Earthy Minimal", mapOf(
                "primary", 0xFF2E3A2F,
                "secondary", 0xFF6B7F5B,
                "tertiary", 0xFFD9C9B2,
                "accent", 0xFFC96F4F,
                "background", 0xFFF8F6EE
        )));

        return Collections.unmodifiableList(list);
    }
}