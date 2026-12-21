package com.otryno.magjrn.core;

import java.util.Collections;
import java.util.List;

/**
 * Immutable representation of a parsed 3584-byte JRS-BLOCK response.
 */
public final class MagJrnResponse {
    public final int rc;
    public final String rcLabel;
    public final String result;
    public final String diag;
    public final long seq;
    public final long count;
    public final String lastChk;
    public final String lastTs;
    public final long[] stock;
    public final boolean[] initialized;
    public final boolean found;
    public final int tailLen;
    public final int pageCount;
    public final List<MovementRecord> page;

    public MagJrnResponse(
            int rc,
            String rcLabel,
            String result,
            String diag,
            long seq,
            long count,
            String lastChk,
            String lastTs,
            long[] stock,
            boolean[] initialized,
            boolean found,
            int tailLen,
            int pageCount,
            List<MovementRecord> page) {
        this.rc = rc;
        this.rcLabel = rcLabel;
        this.result = result;
        this.diag = diag;
        this.seq = seq;
        this.count = count;
        this.lastChk = lastChk;
        this.lastTs = lastTs;
        this.stock = stock;
        this.initialized = initialized;
        this.found = found;
        this.tailLen = tailLen;
        this.pageCount = pageCount;
        this.page = page == null ? Collections.emptyList() : Collections.unmodifiableList(page);
    }

    public boolean isOk() {
        return rc == 0;
    }
}
