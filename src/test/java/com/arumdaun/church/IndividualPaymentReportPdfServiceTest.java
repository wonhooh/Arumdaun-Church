package com.arumdaun.church;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.lowagie.text.DocumentException;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IndividualPaymentReportPdfServiceTest {
    private final IndividualPaymentReportPdfService service = new IndividualPaymentReportPdfService();

    @Test
    void createsPdfWithTenLotRecordsPerPage() throws IOException, DocumentException {
        List<PostgresRepository.IndividualPaymentReportLot> lots = new ArrayList<>();
        for (int lotNumber = 1; lotNumber <= 11; lotNumber++) {
            lots.add(new PostgresRepository.IndividualPaymentReportLot(
                    lotNumber,
                    "홍길동 / Gil Dong Hong",
                    new BigDecimal("700.00"),
                    List.of(new PostgresRepository.ReportTransaction(
                            "PURCHASE", new BigDecimal("700.00"), "Cash", LocalDate.of(2026, 11, 8), "")),
                    ""));
        }

        byte[] pdf = service.generate(lots);
        PdfReader reader = new PdfReader(pdf);
        try {
            assertTrue(pdf.length > 4);
            assertEquals('%', (char) pdf[0]);
            assertEquals(2, reader.getNumberOfPages());
        } finally {
            reader.close();
        }
    }

    @Test
    void addsGeneratedTimestampAndTimeZoneToEveryPage() throws IOException, DocumentException {
        List<PostgresRepository.IndividualPaymentReportLot> lots = new ArrayList<>();
        for (int lotNumber = 1; lotNumber <= 11; lotNumber++) {
            lots.add(new PostgresRepository.IndividualPaymentReportLot(
                    lotNumber,
                    "홍길동 / Gil Dong Hong",
                    new BigDecimal("700.00"),
                    List.of(),
                    ""));
        }

        PdfReader reader = new PdfReader(service.generate(lots));
        try {
            assertEquals(2, reader.getNumberOfPages());
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                String pageText = new PdfTextExtractor(reader).getTextFromPage(page)
                        .replaceAll("\\s+", " ");
                assertTrue(pageText.matches(
                        "(?s).*Document generated on \\d{2}/\\d{2}/\\d{4} .* \\([^)]*\\).*"),
                        pageText);
            }
        } finally {
            reader.close();
        }
    }

    @Test
    void createsAnEmptyReportPdf() throws IOException, DocumentException {
        byte[] pdf = service.generate(List.of());
        PdfReader reader = new PdfReader(pdf);
        try {
            assertEquals(1, reader.getNumberOfPages());
        } finally {
            reader.close();
        }
    }

    @Test
    void generatesPdfForPaidInFullLot() throws IOException, DocumentException {
        List<PostgresRepository.IndividualPaymentReportLot> lots = List.of(
                new PostgresRepository.IndividualPaymentReportLot(
                        240, "송정숙 / Jung Sook Song", new BigDecimal("700"), List.of(), true, ""));

        PdfReader reader = new PdfReader(service.generate(lots));
        try {
            assertEquals(1, reader.getNumberOfPages());
            String pageText = new PdfTextExtractor(reader).getTextFromPage(1);
            String normalizedText = pageText.replaceAll("\\s+", " ");
            assertTrue(normalizedText.contains("PAID IN FULL"), pageText);
            assertTrue(normalizedText.contains("Jung Sook Song"), pageText);
        } finally {
            reader.close();
        }
    }

    @Test
    void includesTransferInPaymentRecordWithoutZeroDollarAmount() throws IOException, DocumentException {
        List<PostgresRepository.IndividualPaymentReportLot> lots = List.of(
                new PostgresRepository.IndividualPaymentReportLot(
                        500,
                        "박혜경 / Holly Hae K Park",
                        new BigDecimal("900"),
                        List.of(new PostgresRepository.ReportTransaction(
                                "TRANSFER",
                                BigDecimal.ZERO,
                                "",
                                LocalDate.of(2026, 11, 8),
                                "",
                                "김민수 / Minsoo Kim")),
                        true,
                        "Family plot; Transfer from 김민수 / Minsoo Kim"));

        PdfReader reader = new PdfReader(service.generate(lots));
        try {
            String pageText = new PdfTextExtractor(reader).getTextFromPage(1);
            String normalizedText = pageText.replaceAll("\\s+", " ");
            assertTrue(normalizedText.contains("TRANSFER"), pageText);
            assertTrue(normalizedText.contains("Family plot"), pageText);
            assertTrue(normalizedText.contains("Transfer from"), pageText);
            assertTrue(normalizedText.contains("Minsoo Kim"), pageText);
            assertFalse(normalizedText.contains("$0.00"), pageText);
        } finally {
            reader.close();
        }
    }
}
