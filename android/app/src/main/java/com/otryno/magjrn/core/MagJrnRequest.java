package com.otryno.magjrn.core;

/**
 * Immutable representation of a MAGJRN request (maps 1:1 to 361-byte JRQ-BLOCK).
 */
public final class MagJrnRequest {
    public final char func;
    public final String dir;
    public final String opid;
    public final String tsIso;
    public final char type;
    public final String material;
    public final int qty;
    public final long refSeq;
    public final String reason;
    public final long fromSeq;
    public final int count;

    public MagJrnRequest(
            char func,
            String dir,
            String opid,
            String tsIso,
            char type,
            String material,
            int qty,
            long refSeq,
            String reason,
            long fromSeq,
            int count) {
        this.func = func;
        this.dir = dir == null ? "" : dir;
        this.opid = opid == null ? "" : opid;
        this.tsIso = tsIso == null ? "" : tsIso;
        this.type = type;
        this.material = material == null ? "" : material;
        this.qty = qty;
        this.refSeq = refSeq;
        this.reason = reason == null ? "" : reason;
        this.fromSeq = fromSeq;
        this.count = count;
    }
}
