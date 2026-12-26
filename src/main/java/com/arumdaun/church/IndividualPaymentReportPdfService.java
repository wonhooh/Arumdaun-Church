package com.arumdaun.church;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Chunk;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

@Service
public class IndividualPaymentReportPdfService {
    private static final int RECORDS_PER_PAGE = 10;
    private static final Color HEADER_BACKGROUND = new Color(232, 238, 232);
    private static final Color BORDER_COLOR = new Color(37, 42, 39);
    private static final DateTimeFormatter GENERATED_AT_FORMAT = DateTimeFormatter
            .ofPattern("MM/dd/yyyy h:mm:ss a z (VV)", Locale.US);

    public byte[] generate(List<PostgresRepository.IndividualPaymentReportLot> lots)
            throws IOException, DocumentException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        BaseFont latinBaseFont = screenLatinBaseFont();
        BaseFont cjkBaseFont = BaseFont.createFont(
                "HYSMyeongJo-Medium", "UniKS-UCS2-H", BaseFont.NOT_EMBEDDED);
        Document document = new Document(PageSize.LETTER.rotate(), 24, 24, 24, 42);
        PdfWriter writer = PdfWriter.getInstance(document, output);
        writer.setPageEvent(new PrintDateFooter(
                new Font(latinBaseFont, 8), GENERATED_AT_FORMAT.format(ZonedDateTime.now())));
        document.open();

        FontSet fonts = new FontSet(latinBaseFont, cjkBaseFont);
        int pageCount = Math.max(1, (lots.size() + RECORDS_PER_PAGE - 1) / RECORDS_PER_PAGE);
        for (int page = 0; page < pageCount; page++) {
            if (page > 0) {
                document.newPage();
            }
            addPageTitle(document, fonts.title());
            PdfPTable table = createTable(fonts);
            int start = page * RECORDS_PER_PAGE;
            int end = Math.min(start + RECORDS_PER_PAGE, lots.size());
            for (int index = start; index < end; index++) {
                addLotRow(table, lots.get(index), fonts.body());
            }
            if (lots.isEmpty()) {
                PdfPCell empty = new PdfPCell(mixedPhrase("No lots found.", fonts.body()));
                empty.setColspan(9);
                empty.setPadding(8);
                table.addCell(empty);
            }
            document.add(table);
        }
        document.close();
        return output.toByteArray();
    }

    private BaseFont screenLatinBaseFont() throws IOException, DocumentException {
        return FontRegistry.findScreenLatinBaseFont();
    }

    private void addPageTitle(Document document, FontPair titleFonts) throws DocumentException {
        com.lowagie.text.Paragraph title = new com.lowagie.text.Paragraph(
                mixedPhrase("** INDIVIDUAL PAYMENT RECORD **", titleFonts));
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingAfter(9);
        document.add(title);
    }

    private PdfPTable createTable(FontSet fonts) throws DocumentException {
        PdfPTable table = new PdfPTable(new float[] { 8, 17, 9, 12, 12, 12, 12, 6, 12 });
        table.setWidthPercentage(100);
        table.setHeaderRows(2);
        table.setSplitRows(false);
        table.setSplitLate(false);

        addHeaderCell(table, "LOT NO.", fonts.header(), 1, 2);
        addHeaderCell(table, "NAME", fonts.header(), 1, 2);
        addHeaderCell(table, "PRICE", fonts.header(), 1, 2);
        addHeaderCell(table, "PAYMENT RECORD", fonts.header(), 4, 1);
        addHeaderCell(table, "PAID IN FULL", fonts.header(), 1, 2);
        addHeaderCell(table, "REMARK", fonts.header(), 1, 2);
        for (String paymentNumber : List.of("1st", "2nd", "3rd", "4th")) {
            addHeaderCell(table, paymentNumber, fonts.header(), 1, 1);
        }
        return table;
    }

    private void addHeaderCell(PdfPTable table, String text, FontPair fonts, int colspan, int rowspan) {
        PdfPCell cell = new PdfPCell(mixedPhrase(text, fonts));
        cell.setColspan(colspan);
        cell.setRowspan(rowspan);
        cell.setBackgroundColor(HEADER_BACKGROUND);
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setPadding(5);
        cell.setBorderColor(BORDER_COLOR);
        table.addCell(cell);
    }

    private void addLotRow(
            PdfPTable table,
            PostgresRepository.IndividualPaymentReportLot lot,
            FontPair bodyFonts) {
        addBodyCell(table, String.format(java.util.Locale.ROOT, "%03d", lot.lotNumber()), bodyFonts,
                Element.ALIGN_CENTER);
        addBodyCell(table, lot.name(), bodyFonts, Element.ALIGN_LEFT);
        addBodyCell(table, DisplayFormats.formatMoney(lot.price()), bodyFonts, Element.ALIGN_CENTER);
        for (int index = 0; index < 4; index++) {
            String content = index < lot.payments().size() ? formatPayment(lot.payments().get(index)) : "";
            addBodyCell(table, content, bodyFonts, Element.ALIGN_CENTER);
        }
        addPaidMarkCell(table, lot.paidInFull());
        addBodyCell(table, lot.remarks(), bodyFonts, Element.ALIGN_LEFT);
    }

    private void addPaidMarkCell(PdfPTable table, boolean paidInFull) {
        PdfPCell cell = new PdfPCell(new Phrase(""));
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setPadding(4);
        cell.setBorderColor(BORDER_COLOR);
        if (paidInFull) {
            cell.setCellEvent((currentCell, position, canvases) -> {
                PdfContentByte canvas = canvases[PdfPTable.TEXTCANVAS];
                float centerX = (position.getLeft() + position.getRight()) / 2;
                float centerY = (position.getBottom() + position.getTop()) / 2;
                canvas.saveState();
                canvas.setLineWidth(1.3f);
                canvas.moveTo(centerX - 5, centerY);
                canvas.lineTo(centerX - 1.5f, centerY - 3.5f);
                canvas.lineTo(centerX + 5.5f, centerY + 4.5f);
                canvas.stroke();
                canvas.restoreState();
            });
        }
        table.addCell(cell);
    }

    private String formatPayment(PostgresRepository.ReportTransaction payment) {
        StringBuilder text = new StringBuilder(payment.type());
        if (payment.date() != null) {
            text.append('\n').append(DisplayFormats.formatDate(payment.date()));
        }
        if ("TRANSFER".equals(payment.type())) {
            return text.toString();
        }
        if (payment.amount() != null) {
            text.append('\n').append(DisplayFormats.formatMoney(payment.amount()));
        }
        if (payment.method() != null && !payment.method().isBlank()) {
            text.append('\n').append(payment.method());
        }
        return text.toString();
    }

    private void addBodyCell(PdfPTable table, String text, FontPair fonts, int alignment) {
        PdfPCell cell = new PdfPCell(mixedPhrase(text, fonts));
        cell.setHorizontalAlignment(alignment);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setPadding(4);
        cell.setBorderColor(BORDER_COLOR);
        table.addCell(cell);
    }

    private Phrase mixedPhrase(String text, FontPair fonts) {
        Phrase phrase = new Phrase();
        if (text == null || text.isEmpty()) {
            return phrase;
        }

        StringBuilder run = new StringBuilder();
        Font runFont = null;
        for (int offset = 0; offset < text.length();) {
            int codePoint = text.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (codePoint == '\n') {
                addFontRun(phrase, run, runFont);
                phrase.add(Chunk.NEWLINE);
                runFont = null;
                continue;
            }

            Font nextFont = isCjk(codePoint) ? fonts.cjk() : fonts.latin();
            if (runFont != null && runFont != nextFont) {
                addFontRun(phrase, run, runFont);
            }
            run.appendCodePoint(codePoint);
            runFont = nextFont;
        }
        addFontRun(phrase, run, runFont);
        return phrase;
    }

    private void addFontRun(Phrase phrase, StringBuilder run, Font font) {
        if (!run.isEmpty()) {
            phrase.add(new Chunk(run.toString(), font));
            run.setLength(0);
        }
    }

    private boolean isCjk(int codePoint) {
        return (codePoint >= 0x1100 && codePoint <= 0x11ff)
                || (codePoint >= 0x2e80 && codePoint <= 0x2eff)
                || (codePoint >= 0x3000 && codePoint <= 0x303f)
                || (codePoint >= 0x3130 && codePoint <= 0x318f)
                || (codePoint >= 0x3400 && codePoint <= 0x4dbf)
                || (codePoint >= 0x4e00 && codePoint <= 0x9fff)
                || (codePoint >= 0xac00 && codePoint <= 0xd7af)
                || (codePoint >= 0xf900 && codePoint <= 0xfaff)
                || (codePoint >= 0xff00 && codePoint <= 0xffef);
    }

    private record FontPair(Font latin, Font cjk) {
    }

    private record FontSet(FontPair title, FontPair header, FontPair body) {
        FontSet(BaseFont latinBaseFont, BaseFont cjkBaseFont) {
            this(
                    new FontPair(new Font(latinBaseFont, 12, Font.BOLD), new Font(cjkBaseFont, 12, Font.BOLD)),
                    new FontPair(new Font(latinBaseFont, 8, Font.BOLD), new Font(cjkBaseFont, 8, Font.BOLD)),
                    new FontPair(new Font(latinBaseFont, 7, Font.NORMAL), new Font(cjkBaseFont, 7, Font.NORMAL)));
        }
    }

    private static final class FontRegistry {
        static {
            FontFactory.registerDirectories();
        }

        private static BaseFont findScreenLatinBaseFont() throws IOException, DocumentException {
            for (String family : List.of("Georgia", "Times New Roman")) {
                if (FontFactory.isRegistered(family)) {
                    Font font = FontFactory.getFont(
                            family, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED, 12, Font.NORMAL);
                    if (font.getBaseFont() != null) {
                        return font.getBaseFont();
                    }
                }
            }
            return BaseFont.createFont(BaseFont.TIMES_ROMAN, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
        }
    }

    private static final class PrintDateFooter extends PdfPageEventHelper {
        private final Font font;
        private final String generatedAt;

        private PrintDateFooter(Font font, String generatedAt) {
            this.font = font;
            this.generatedAt = generatedAt;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            ColumnText.showTextAligned(writer.getDirectContent(), Element.ALIGN_LEFT,
                    new Phrase("Document generated on " + generatedAt, font),
                    document.left(), 18, 0);
        }
    }
}
