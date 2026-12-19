package com.sidbi.bds.common.util;

public final class References {

    private References() {
    }

    public static String of(String prefix, long seq) {
        return "BDS-" + prefix + "-" + String.format("%06d", seq);
    }

    /** MongoDB variant — uses the last 8 hex chars of the ObjectId as a compact unique suffix. */
    public static String of(String prefix, String mongoId) {
        if (mongoId == null || mongoId.isBlank()) {
            return "BDS-" + prefix + "-UNKNOWN";
        }
        String tail = mongoId.length() >= 8 ? mongoId.substring(mongoId.length() - 8) : mongoId;
        return "BDS-" + prefix + "-" + tail.toUpperCase();
    }
}
