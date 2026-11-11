package iuh.fit.conversationservice.util;

import java.nio.charset.StandardCharsets;
import java.util.List;

public final class CsvRows {

    private static final String BOM = "﻿";
    private static final String LINE_END = "\r\n";

    private final StringBuilder csv = new StringBuilder(BOM);

    public CsvRows line(List<String> cells) {
        csv.append(String.join(",", cells)).append(LINE_END);
        return this;
    }

    public byte[] toBytes() {
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static String text(String value) {
        if (value == null) {
            return "";
        }
        String safe = value;
        if (!safe.isEmpty() && "=+-@\t\r".indexOf(safe.charAt(0)) >= 0) {
            safe = "'" + safe;
        }
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }
}
