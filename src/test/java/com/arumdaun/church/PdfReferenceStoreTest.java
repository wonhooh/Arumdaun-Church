package com.arumdaun.church;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

class PdfReferenceStoreTest {
    @TempDir
    Path temporaryDirectory;

    private Path dataFile;
    private PdfReferenceStore store;

    @BeforeEach
    void setUp() throws Exception {
        dataFile = temporaryDirectory.resolve("pdf-lot-reference.json");
        Files.writeString(dataFile, "{\"formatVersion\":1,\"lots\":[]}");
        ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        store = new PdfReferenceStore(objectMapper, dataFile.toString());
    }

    @Test
    void loadsUnreviewedLotsAndPersistsEditsWithoutDroppingOtherLots() throws Exception {
        assertEquals(PdfReferenceRecord.unreviewed(12), store.get(12));

        PdfReferenceRecord firstLot = new PdfReferenceRecord(
                12, "김민수", new BigDecimal("900.00"),
                List.of(new PdfReferenceRecord.Payment(
                        LocalDate.parse("2020-02-03"), new BigDecimal("100.00"), "Cash")),
                true, "", List.of("name", "price", "payments", "paidInFull", "remarks"),
                12,
                Map.of("name", List.of(new PdfReferenceRecord.OcrCandidate("김민수", 0.8))));
        store.save(12, firstLot);
        store.save(13, new PdfReferenceRecord(
                13, "박지민", null, List.of(), null, null, List.of()));

        PdfReferenceStore reloaded = new PdfReferenceStore(
                new ObjectMapper().registerModule(new JavaTimeModule()), dataFile.toString());
        assertEquals(firstLot, reloaded.get(12));
        assertEquals("박지민", reloaded.get(13).name());
        assertEquals(2, new ObjectMapper().readTree(dataFile.toFile()).path("lots").size());
    }

    @Test
    void treatsOmittedOptionalReferenceFieldsAsUnreviewed() throws Exception {
        Files.writeString(dataFile, "{\"formatVersion\":1,\"lots\":[{\"lotNumber\":12}]}");

        assertEquals(PdfReferenceRecord.unreviewed(12), store.get(12));
    }

    @Test
    void allowsNullNameToBeConfirmedAsBlankInThePdf() throws Exception {
        store.save(14, new PdfReferenceRecord(
                14, null, null, List.of(), null, null, List.of("name")));

        assertEquals(List.of("name"), store.get(14).verifiedFields());
        PdfReferenceStore.LotVerificationStatus status = store.getVerificationStatuses().get(13);
        org.junit.jupiter.api.Assertions.assertTrue(status.pdfNameVerified());
        org.junit.jupiter.api.Assertions.assertFalse(status.pdfNamePresent());
    }

    @Test
    void readsConfirmedUnassignedLotAndOcrCandidateData() throws Exception {
        PdfReferenceStore referenceFile = new PdfReferenceStore(
                new ObjectMapper().registerModule(new JavaTimeModule()),
                Path.of("data/pdf-lot-reference.json").toString());

        PdfReferenceRecord lot1 = referenceFile.get(1);
        PdfReferenceRecord lot52 = referenceFile.get(52);

        assertEquals(List.of("name"), lot1.verifiedFields());
        PdfReferenceStore.LotVerificationStatus lot1Status =
                referenceFile.getVerificationStatuses().getFirst();
        org.junit.jupiter.api.Assertions.assertTrue(lot1Status.pdfNameVerified());
        org.junit.jupiter.api.Assertions.assertFalse(lot1Status.pdfNamePresent());
        assertEquals(6, lot52.sourcePage());
        assertEquals(List.of(), lot52.verifiedFields());
        org.junit.jupiter.api.Assertions.assertFalse(lot52.ocrCandidates().isEmpty());
    }

    @Test
    void listsVerifiedAndUnverifiedFieldsForEveryLot() throws Exception {
        store.save(12, new PdfReferenceRecord(
                12,
                "Test name",
                new BigDecimal("700.00"),
                List.of(),
                null,
                null,
                List.of("price", "name"),
                2,
                Map.of()));

        List<PdfReferenceStore.LotVerificationStatus> statuses = store.getVerificationStatuses();

        assertEquals(500, statuses.size());
        assertEquals(PdfReferenceRecord.unreviewed(1).verifiedFields(), statuses.getFirst().verifiedFields());
        PdfReferenceStore.LotVerificationStatus lot12 = statuses.get(11);
        assertEquals(12, lot12.lotNumber());
        assertEquals(2, lot12.sourcePage());
        assertEquals(List.of("name", "price"), lot12.verifiedFields());
        assertEquals(List.of("payments", "paidInFull", "remarks"), lot12.unverifiedFields());
    }

    @Test
    void rejectsIncompleteOrUnsupportedConfirmedFields() {
        PdfReferenceRecord missingPrice = new PdfReferenceRecord(
                12, "김민수", null, List.of(), null, null, List.of("price"));
        PdfReferenceRecord unsupportedField = new PdfReferenceRecord(
                12, null, null, List.of(), null, null, List.of("phone"));

        assertThrows(IllegalArgumentException.class, () -> store.save(12, missingPrice));
        assertThrows(IllegalArgumentException.class, () -> store.save(12, unsupportedField));
    }
}
