package com.arumdaun.church;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PdfReferenceController.class)
@Import(SecurityConfig.class)
class PdfReferenceControllerTest {
    private static final String ADMIN_AUTHORIZATION = "Basic " + Base64.getEncoder().encodeToString(
            "admin:change-me".getBytes(StandardCharsets.UTF_8));

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private PdfReferenceStore referenceStore;

    @MockBean
    private PostgresRepository repository;

    @Test
    void comparisonRequiresAdminAndReportsOnlyConfirmedDifferences() throws Exception {
        PdfReferenceRecord reference = new PdfReferenceRecord(
                119,
                "조미숙 / Cho Mi Suk",
                new BigDecimal("700.00"),
                List.of(
                        new PdfReferenceRecord.Payment(
                                LocalDate.parse("2004-02-08"), new BigDecimal("100"), null),
                        new PdfReferenceRecord.Payment(
                                LocalDate.parse("2008-05-18"), new BigDecimal("600"), null)),
                true,
                "완납",
                List.of("price", "payments", "paidInFull", "remarks"));
        PostgresRepository.LotVerificationSnapshot database = new PostgresRepository.LotVerificationSnapshot(
                119,
                "조미숙 / Cho Mi Suk",
                new BigDecimal("700.00"),
                false,
                "",
                List.of(new PostgresRepository.VerificationTransaction(
                        "PURCHASE",
                        LocalDate.parse("2004-02-08"),
                        new BigDecimal("100"),
                        null,
                        "")));
        when(referenceStore.get(119)).thenReturn(reference);
        when(repository.getLotVerificationSnapshot(119)).thenReturn(database);

        mockMvc.perform(get("/api/admin/pdf-reference/lots/119"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/pdf-reference/lots/119")
                        .header("Authorization", ADMIN_AUTHORIZATION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference.lotNumber").value(119))
                .andExpect(jsonPath("$.differences.length()").value(2))
                .andExpect(jsonPath("$.differences[0].field").value("payments"))
                .andExpect(jsonPath("$.differences[1].field").value("paidInFull"));
    }

    @Test
    void nullPdfNameMatchesEmptyLocalName() throws Exception {
        when(referenceStore.get(21)).thenReturn(new PdfReferenceRecord(
                21, null, null, List.of(), null, null, List.of("name")));
        when(repository.getLotVerificationSnapshot(21)).thenReturn(
                new PostgresRepository.LotVerificationSnapshot(
                        21, "", new BigDecimal("700.00"), false, "", List.of()));

        mockMvc.perform(get("/api/admin/pdf-reference/lots/21")
                        .header("Authorization", ADMIN_AUTHORIZATION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.differences.length()").value(0));
    }

    @Test
    void unverifiedReferenceFieldsDoNotProduceWarnings() throws Exception {
        when(referenceStore.get(20)).thenReturn(PdfReferenceRecord.unreviewed(20));
        when(repository.getLotVerificationSnapshot(20)).thenReturn(
                new PostgresRepository.LotVerificationSnapshot(
                        20, "Current database name", new BigDecimal("700.00"), false, "", List.of()));

        mockMvc.perform(get("/api/admin/pdf-reference/lots/20")
                        .header("Authorization", ADMIN_AUTHORIZATION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.differences.length()").value(0));
    }

    @Test
    void verificationStatusEndpointSeparatesReviewedAndUnreviewedFields() throws Exception {
        when(referenceStore.getVerificationStatuses()).thenReturn(List.of(
                new PdfReferenceStore.LotVerificationStatus(
                        1,
                        1,
                        List.of("name"),
                        List.of("price", "payments", "paidInFull", "remarks"),
                        true,
                        false,
                        false)));
        when(repository.getLotAssignmentStatuses()).thenReturn(java.util.Map.of(1, false));

        mockMvc.perform(get("/api/admin/pdf-reference/status"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/pdf-reference/status")
                        .header("Authorization", ADMIN_AUTHORIZATION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].lotNumber").value(1))
                .andExpect(jsonPath("$[0].verifiedFields[0]").value("name"))
                .andExpect(jsonPath("$[0].localAssigned").value(false))
                .andExpect(jsonPath("$[0].assignmentMatches").value(true))
                .andExpect(jsonPath("$[0].unassignedInBoth").value(true))
                .andExpect(jsonPath("$[0].fullyVerified").value(true));
    }
}
