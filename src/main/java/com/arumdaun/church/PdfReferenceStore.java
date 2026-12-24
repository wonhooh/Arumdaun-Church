package com.arumdaun.church;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class PdfReferenceStore {
    private static final int FORMAT_VERSION = 1;
    private static final List<String> FIELD_ORDER = List.of(
            "name", "price", "payments", "paidInFull", "remarks");
    private static final Set<String> FIELDS = Set.copyOf(FIELD_ORDER);
    private static final Set<String> OCR_FIELDS = Set.of(
            "name", "price", "payment1", "payment2", "payment3", "payment4", "remarks");

    private final ObjectMapper objectMapper;
    private final Path file;

    public PdfReferenceStore(
            ObjectMapper objectMapper,
            @Value("${cemetery.reference-data.path:data/pdf-lot-reference.json}") String filePath) {
        this.objectMapper = objectMapper;
        this.file = Path.of(filePath).toAbsolutePath().normalize();
    }

    public synchronized PdfReferenceRecord get(int lotNumber) throws IOException {
        validateLotNumber(lotNumber);
        return readAll().stream()
                .filter(record -> record.lotNumber() == lotNumber)
                .findFirst()
                .orElseGet(() -> PdfReferenceRecord.unreviewed(lotNumber));
    }

    public synchronized List<LotVerificationStatus> getVerificationStatuses() throws IOException {
        Map<Integer, PdfReferenceRecord> recordsByLot = new HashMap<>();
        readAll().forEach(record -> recordsByLot.put(record.lotNumber(), record));
        return IntStream.rangeClosed(1, 500)
                .mapToObj(lotNumber -> {
                    PdfReferenceRecord record = recordsByLot.getOrDefault(
                            lotNumber, PdfReferenceRecord.unreviewed(lotNumber));
                    List<String> verifiedFields = FIELD_ORDER.stream()
                            .filter(record.verifiedFields()::contains)
                            .toList();
                    List<String> unverifiedFields = FIELD_ORDER.stream()
                            .filter(field -> !record.verifiedFields().contains(field))
                            .toList();
                    return new LotVerificationStatus(
                            lotNumber,
                            record.sourcePage(),
                            verifiedFields,
                            unverifiedFields,
                            record.verifiedFields().contains("name"),
                            record.name() != null && !record.name().isBlank(),
                            record.ocrCandidates().containsKey("name")
                                    && !record.ocrCandidates().get("name").isEmpty());
                })
                .toList();
    }

    public synchronized PdfReferenceRecord save(int lotNumber, PdfReferenceRecord record) throws IOException {
        validateLotNumber(lotNumber);
        if (record == null || record.lotNumber() != lotNumber) {
            throw new IllegalArgumentException("Reference lot number must match the requested lot");
        }
        PdfReferenceRecord normalized = normalize(record);
        validate(normalized);

        List<PdfReferenceRecord> records = new ArrayList<>(readAll());
        records.removeIf(existing -> existing.lotNumber() == lotNumber);
        records.add(normalized);
        records.sort(java.util.Comparator.comparingInt(PdfReferenceRecord::lotNumber));
        writeAll(records);
        return normalized;
    }

    private List<PdfReferenceRecord> readAll() throws IOException {
        if (!Files.isRegularFile(file)) {
            throw new IOException("PDF reference data file is missing: " + file);
        }
        VersionedReferenceData data = objectMapper.readValue(file.toFile(), VersionedReferenceData.class);
        if (data == null || data.formatVersion() != FORMAT_VERSION || data.lots() == null) {
            throw new IOException("PDF reference data must have formatVersion 1 and a lots array");
        }
        List<PdfReferenceRecord> records = new ArrayList<>();
        Set<Integer> lotNumbers = new HashSet<>();
        for (PdfReferenceRecord record : data.lots()) {
            try {
                validate(record);
            } catch (IllegalArgumentException exception) {
                throw new IOException("Invalid PDF reference record", exception);
            }
            if (!lotNumbers.add(record.lotNumber())) {
                throw new IOException("Duplicate PDF reference lot: " + record.lotNumber());
            }
            records.add(normalize(record));
        }
        return records;
    }

    private void writeAll(List<PdfReferenceRecord> records) throws IOException {
        Files.createDirectories(file.getParent());
        Path temporaryFile = Files.createTempFile(file.getParent(), "pdf-lot-reference-", ".tmp");
        try {
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(
                    temporaryFile.toFile(), new VersionedReferenceData(FORMAT_VERSION, records));
            try {
                Files.move(temporaryFile, file, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporaryFile, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporaryFile);
        }
    }

    private static void validate(PdfReferenceRecord record) {
        if (record == null) {
            throw new IllegalArgumentException("Reference record is required");
        }
        validateLotNumber(record.lotNumber());
        if (record.sourcePage() != null && (record.sourcePage() < 1 || record.sourcePage() > 50)) {
            throw new IllegalArgumentException("Source page must be between 1 and 50");
        }
        if (record.name() != null && record.name().isBlank()) {
            throw new IllegalArgumentException("Name must not be blank");
        }
        if (record.price() != null && record.price().signum() < 0) {
            throw new IllegalArgumentException("Price must be zero or greater");
        }
        List<String> verifiedFields = record.verifiedFields() == null ? List.of() : record.verifiedFields();
        if (new HashSet<>(verifiedFields).size() != verifiedFields.size()
                || verifiedFields.stream().anyMatch(field -> field == null || !FIELDS.contains(field))) {
            throw new IllegalArgumentException("Reference verifiedFields contains an unsupported or duplicate field");
        }
        if (verifiedFields.contains("name") && record.name() != null && record.name().isBlank()) {
            throw new IllegalArgumentException("A confirmed name must not be blank");
        }
        if (verifiedFields.contains("price")
                && (record.price() == null || record.price().signum() < 0)) {
            throw new IllegalArgumentException("A confirmed price must be zero or greater");
        }
        if (verifiedFields.contains("paidInFull") && record.paidInFull() == null) {
            throw new IllegalArgumentException("A confirmed paid-in-full value is required");
        }
        if (verifiedFields.contains("payments")) {
            if (record.payments() == null || record.payments().stream().anyMatch(
                    payment -> payment == null || payment.date() == null || payment.amount() == null)) {
                throw new IllegalArgumentException("Confirmed payments require a date and amount");
            }
        }
        if (verifiedFields.contains("remarks") && record.remarks() == null) {
            throw new IllegalArgumentException("Confirmed remarks are required (use an empty string if none)");
        }
        if (record.payments() != null && record.payments().stream().anyMatch(
                payment -> payment == null || payment.date() == null || payment.amount() == null
                        || payment.amount().signum() < 0)) {
            throw new IllegalArgumentException("Each payment requires a date and a nonnegative amount");
        }
        if (record.ocrCandidates() != null) {
            for (Map.Entry<String, List<PdfReferenceRecord.OcrCandidate>> entry
                    : record.ocrCandidates().entrySet()) {
                if (!OCR_FIELDS.contains(entry.getKey()) || entry.getValue() == null
                        || entry.getValue().stream().anyMatch(candidate -> candidate == null
                                || candidate.text() == null || candidate.text().isBlank()
                                || !Double.isFinite(candidate.confidence())
                                || candidate.confidence() < 0 || candidate.confidence() > 1)) {
                    throw new IllegalArgumentException("Invalid OCR candidate data");
                }
            }
        }
    }

    private static PdfReferenceRecord normalize(PdfReferenceRecord record) {
        return new PdfReferenceRecord(
                record.lotNumber(),
                record.name(),
                record.price(),
                record.payments() == null ? List.of() : record.payments(),
                record.paidInFull(),
                record.remarks(),
                record.verifiedFields() == null ? List.of() : record.verifiedFields(),
                record.sourcePage(),
                record.ocrCandidates() == null ? Map.of() : record.ocrCandidates());
    }

    private static void validateLotNumber(int lotNumber) {
        if (lotNumber < 1 || lotNumber > 500) {
            throw new IllegalArgumentException("Lot number must be between 1 and 500");
        }
    }

    public record VersionedReferenceData(int formatVersion, List<PdfReferenceRecord> lots) {
    }

    public record LotVerificationStatus(
            int lotNumber,
            Integer sourcePage,
            List<String> verifiedFields,
            List<String> unverifiedFields,
            boolean pdfNameVerified,
            boolean pdfNamePresent,
            boolean hasNameOcrCandidates) {
    }
}
