package com.arumdaun.church;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record PdfReferenceRecord(
        int lotNumber,
        String name,
        BigDecimal price,
        List<Payment> payments,
        Boolean paidInFull,
        String remarks,
        List<String> verifiedFields,
        Integer sourcePage,
        Map<String, List<OcrCandidate>> ocrCandidates) {

    public PdfReferenceRecord(
            int lotNumber,
            String name,
            BigDecimal price,
            List<Payment> payments,
            Boolean paidInFull,
            String remarks,
            List<String> verifiedFields) {
        this(lotNumber, name, price, payments, paidInFull, remarks, verifiedFields, null, Map.of());
    }

    public static PdfReferenceRecord unreviewed(int lotNumber) {
        return new PdfReferenceRecord(lotNumber, null, null, List.of(), null, null, List.of(), null, Map.of());
    }

    public record Payment(LocalDate date, BigDecimal amount, String method) {
    }

    public record OcrCandidate(String text, double confidence) {
    }
}
