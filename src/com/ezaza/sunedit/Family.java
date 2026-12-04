package com.ezaza.sunedit;

import android.content.res.AssetManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.security.MessageDigest;
import java.util.Locale;

/** Exact matches for user-provided sample files. This never guesses a receiver model. */
public class Family {
    public static class Info {
        public String family = "";
        public String source = "";
        public String guide = "";
    }

    public static Info find(AssetManager assets, byte[] raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw);
            StringBuilder hash = new StringBuilder();
            for (byte b : digest) hash.append(String.format(Locale.ROOT, "%02x", b & 255));
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(assets.open("families.tsv"), "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String[] parts = line.split("\\t", -1);
                    if (parts.length >= 2 && parts[0].equals(hash.toString())) {
                        Info info = new Info();
                        info.family = parts[1];
                        if (parts.length > 2) info.source = parts[2];
                        if (parts.length > 3) info.guide = parts[3];
                        return info;
                    }
                }
            }
        } catch (Exception ignored) { }
        return null;
    }
}
