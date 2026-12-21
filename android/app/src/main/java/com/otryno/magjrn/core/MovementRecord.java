package com.otryno.magjrn.core;

/**
 * Parsed 170-byte MOV-REC record returned in JRS-PAGE.
 */
public final class MovementRecord {
    public final long seq;
    public final String opid;
    public final String tsUtc;
    public final int tzMin;
    public final char type;
    public final String material;
    public final int qty;
    public final int delta;
    public final long refSeq;
    public final String reason;
    public final String checksum;
    public final char endSentinel;

    public MovementRecord(
            long seq,
            String opid,
            String tsUtc,
            int tzMin,
            char type,
            String material,
            int qty,
            int delta,
            long refSeq,
            String reason,
            String checksum,
            char endSentinel) {
        this.seq = seq;
        this.opid = opid;
        this.tsUtc = tsUtc;
        this.tzMin = tzMin;
        this.type = type;
        this.material = material;
        this.qty = qty;
        this.delta = delta;
        this.refSeq = refSeq;
        this.reason = reason;
        this.checksum = checksum;
        this.endSentinel = endSentinel;
    }

    public String formattedUtc() {
        if (tsUtc == null || tsUtc.length() != 14) {
            return tsUtc == null ? "" : tsUtc;
        }
        return tsUtc.substring(0, 4) + "-" + tsUtc.substring(4, 6) + "-" + tsUtc.substring(6, 8)
                + " " + tsUtc.substring(8, 10) + ":" + tsUtc.substring(10, 12) + ":" + tsUtc.substring(12, 14) + "Z";
    }
}
