package com.arumdaun.church;

import java.io.IOException;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@RestController
@SecurityRequirement(name = "adminBasicAuth")
public class PdfReferenceController {
    private final PdfReferenceStore referenceStore;
    private final PostgresRepository repository;

    public PdfReferenceController(PdfReferenceStore referenceStore, PostgresRepository repository) {
        this.referenceStore = referenceStore;
        this.repository = repository;
    }

    @GetMapping("/api/admin/pdf-reference/lots/{lotNumber}")
    public LotReferenceComparison getLotReference(@PathVariable int lotNumber) {
        try {
            return compare(referenceStore.get(lotNumber));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to read PDF reference data", exception);
        }
    }

    @GetMapping("/api/admin/pdf-reference/status")
    public List<LotVerificationStatus> getVerificationStatuses() {
        try {
            Map<Integer, Boolean> assignmentStatuses = repository.getLotAssignmentStatuses();
            return referenceStore.getVerificationStatuses().stream()
                    .map(reference -> {
                        Boolean localAssigned = assignmentStatuses.get(reference.lotNumber());
                        boolean unassignedInBoth = reference.pdfNameVerified()
                                && !reference.pdfNamePresent()
                                && Boolean.FALSE.equals(localAssigned);
                        Boolean assignmentMatches = reference.pdfNameVerified() && localAssigned != null
                                ? reference.pdfNamePresent() == localAssigned
                                : null;
                        boolean fullyVerified = reference.unverifiedFields().isEmpty() || unassignedInBoth;
                        return new LotVerificationStatus(
                                reference.lotNumber(),
                                reference.sourcePage(),
                                reference.verifiedFields(),
                                reference.unverifiedFields(),
                                reference.pdfNameVerified(),
                                reference.pdfNamePresent(),
                                reference.hasNameOcrCandidates(),
                                localAssigned,
                                assignmentMatches,
                                unassignedInBoth,
                                fullyVerified);
                    })
                    .toList();
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to read PDF reference data", exception);
        }
    }

    @PutMapping("/api/admin/pdf-reference/lots/{lotNumber}")
    public LotReferenceComparison saveLotReference(
            @PathVariable int lotNumber,
            @RequestBody PdfReferenceRecord reference) {
        try {
            return compare(referenceStore.save(lotNumber, reference));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to save PDF reference data", exception);
        }
    }

    private LotReferenceComparison compare(PdfReferenceRecord reference) {
        PostgresRepository.LotVerificationSnapshot database =
                repository.getLotVerificationSnapshot(reference.lotNumber());
        List<ReferenceDifference> differences = new ArrayList<>();
        for (String field : reference.verifiedFields()) {
            if ("remarks".equals(field)) {
                continue;
            }
            Object referenceValue = switch (field) {
                case "name" -> reference.name();
                case "price" -> reference.price();
                case "payments" -> reference.payments();
                case "paidInFull" -> reference.paidInFull();
                default -> throw new IllegalStateException("Unsupported verified field: " + field);
            };
            Object databaseValue = switch (field) {
                case "name" -> database.name();
                case "price" -> database.price();
                case "payments" -> databasePayments(database);
                case "paidInFull" -> database.paidInFull();
                default -> throw new IllegalStateException("Unsupported verified field: " + field);
            };
            boolean matches = switch (field) {
                case "name" -> normalize((String) referenceValue).equals(normalize((String) databaseValue));
                case "price" -> sameAmount((BigDecimal) referenceValue, (BigDecimal) databaseValue);
                case "payments" -> paymentsMatch(reference.payments(), database);
                case "paidInFull" -> reference.paidInFull().equals(database.paidInFull());
                default -> false;
            };
            if (!matches) {
                differences.add(new ReferenceDifference(field, referenceValue, databaseValue));
            }
        }
        return new LotReferenceComparison(reference, database, differences);
    }

    private static List<PostgresRepository.VerificationTransaction> databasePayments(
            PostgresRepository.LotVerificationSnapshot database) {
        return database.transactions().stream()
                .filter(transaction -> "PURCHASE".equals(transaction.type()) || "PAYMENT".equals(transaction.type()))
                .toList();
    }

    private static boolean paymentsMatch(
            List<PdfReferenceRecord.Payment> referencePayments,
            PostgresRepository.LotVerificationSnapshot database) {
        List<PdfReferenceRecord.Payment> expected = new ArrayList<>(referencePayments);
        List<PostgresRepository.VerificationTransaction> actual = new ArrayList<>(databasePayments(database));
        expected.sort(Comparator.comparing(PdfReferenceRecord.Payment::date)
                .thenComparing(PdfReferenceRecord.Payment::amount));
        actual.sort(Comparator.comparing(PostgresRepository.VerificationTransaction::date)
                .thenComparing(PostgresRepository.VerificationTransaction::amount));
        if (expected.size() != actual.size()) {
            return false;
        }
        for (int index = 0; index < expected.size(); index++) {
            PdfReferenceRecord.Payment expectedPayment = expected.get(index);
            PostgresRepository.VerificationTransaction actualPayment = actual.get(index);
            if (!expectedPayment.date().equals(actualPayment.date())
                    || !sameAmount(expectedPayment.amount(), actualPayment.amount())
                    || (expectedPayment.method() != null && !expectedPayment.method().isBlank()
                        && !normalize(expectedPayment.method()).equals(normalize(actualPayment.method())))) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameAmount(BigDecimal left, BigDecimal right) {
        return left != null && right != null && left.compareTo(right) == 0;
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]", "");
    }

    public record ReferenceDifference(String field, Object referenceValue, Object databaseValue) {
    }

    public record LotReferenceComparison(
            PdfReferenceRecord reference,
            PostgresRepository.LotVerificationSnapshot database,
            List<ReferenceDifference> differences) {
    }

    public record LotVerificationStatus(
            int lotNumber,
            Integer sourcePage,
            List<String> verifiedFields,
            List<String> unverifiedFields,
            boolean pdfNameVerified,
            boolean pdfNamePresent,
            boolean hasNameOcrCandidates,
            Boolean localAssigned,
            Boolean assignmentMatches,
            boolean unassignedInBoth,
            boolean fullyVerified) {
    }
}
