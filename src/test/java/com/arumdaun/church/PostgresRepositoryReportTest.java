package com.arumdaun.church;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PostgresRepositoryReportTest {
    private static final LocalDate TRANSFER_DATE = LocalDate.of(2019, 5, 19);

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final PostgresRepository repository = new PostgresRepository(jdbcTemplate, new ObjectMapper());

    @Test
    @SuppressWarnings("unchecked")
    void paymentQuestionLotsQueryIncludesAssignedLotsWithMismatchedTotalsAndFormatsClientName() throws Exception {
        ResultSet lot = mock(ResultSet.class);
        when(lot.getInt("lot_number")).thenReturn(240);
        when(lot.getBigDecimal("price")).thenReturn(new BigDecimal("700"));
        when(lot.getBigDecimal("total_payments")).thenReturn(new BigDecimal("450"));
        when(lot.getString("korean_name")).thenReturn("송정숙");
        when(lot.getString("given_name")).thenReturn("Jung Sook");
        when(lot.getString("middle_name")).thenReturn("");
        when(lot.getString("surname")).thenReturn("Song");
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(lot, 0));
        }).when(jdbcTemplate).query(anyString(), any(RowMapper.class));

        PostgresRepository.PaymentQuestionLot lotWithPaymentQuestion =
                repository.getLotsWithPaymentQuestions().getFirst();

        assertEquals(240, lotWithPaymentQuestion.lotNumber());
        assertEquals("송정숙 / Jung Sook Song", lotWithPaymentQuestion.name());
        assertEquals(new BigDecimal("700"), lotWithPaymentQuestion.price());
        assertEquals(new BigDecimal("450"), lotWithPaymentQuestion.totalPayments());
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).query(sql.capture(), any(RowMapper.class));
        assertTrue(sql.getValue().contains("WHERE l.client_id IS NOT NULL"));
        assertTrue(sql.getValue().contains("COALESCE(n.amount_paid, 0) <> l.price"));
        assertTrue(sql.getValue().contains("MAX(transaction_date) AS transaction_date"));
        assertTrue(sql.getValue().contains("t.transaction_date >= p.transaction_date"));
        assertFalse(sql.getValue().contains("t.id >= p.id"));
        assertTrue(sql.getValue().contains("WHEN 'REFUND' THEN -t.amount"));
        assertFalse(sql.getValue().contains("paid_in_full"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void transferAppearsInPaymentRecordAndRemarkWithoutAmount() throws Exception {
        UUID clientId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        ResultSet lot = mock(ResultSet.class);
        when(lot.getInt("lot_number")).thenReturn(240);
        when(lot.getBigDecimal("price")).thenReturn(new BigDecimal("700"));
        when(lot.getBoolean("paid_in_full")).thenReturn(true);
        when(lot.getObject("client_id", UUID.class)).thenReturn(clientId);
        when(lot.getString("information")).thenReturn("  Family plot  ");
        when(lot.getString("korean_name")).thenReturn("송정숙");
        when(lot.getString("given_name")).thenReturn("Jung Sook");
        when(lot.getString("middle_name")).thenReturn("");
        when(lot.getString("surname")).thenReturn("Song");
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(lot, 0));
        }).when(jdbcTemplate).query(contains("FROM lots l"), any(RowMapper.class));

        ResultSet transfer = mock(ResultSet.class);
        when(transfer.getObject("id", UUID.class)).thenReturn(transactionId);
        when(transfer.getInt("lot_number")).thenReturn(240);
        when(transfer.getString("transaction_type")).thenReturn("TRANSFER");
        when(transfer.getBigDecimal("amount")).thenReturn(BigDecimal.ZERO);
        when(transfer.getDate("transaction_date")).thenReturn(Date.valueOf(TRANSFER_DATE));
        when(transfer.getString("transfer_from_korean_name")).thenReturn("김민수");
        when(transfer.getString("transfer_from_given_name")).thenReturn("Minsoo");
        when(transfer.getString("transfer_from_middle_name")).thenReturn("");
        when(transfer.getString("transfer_from_surname")).thenReturn("Kim");
        doAnswer(invocation -> {
            RowCallbackHandler rowCallbackHandler = invocation.getArgument(1);
            rowCallbackHandler.processRow(transfer);
            return null;
        }).when(jdbcTemplate).query(contains("FROM transactions t"), any(RowCallbackHandler.class));

        PostgresRepository.IndividualPaymentReportLot report =
                repository.getIndividualPaymentReport().getFirst();

        assertTrue(report.paidInFull());
        assertEquals(clientId, report.clientId());
        assertEquals(1, report.payments().size());
        assertEquals(transactionId, report.payments().getFirst().id());
        assertEquals("TRANSFER", report.payments().getFirst().type());
        assertEquals("김민수 / Minsoo Kim", report.payments().getFirst().transferFromName());
        assertEquals("Family plot; Transfer from 김민수 / Minsoo Kim: "
                        + DisplayFormats.formatDate(TRANSFER_DATE),
                report.remarks());
        assertFalse(report.remarks().contains("$"));
        ArgumentCaptor<String> transactionQuery = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).query(transactionQuery.capture(), any(RowCallbackHandler.class));
        assertTrue(transactionQuery.getValue().replaceAll("\\s+", " ")
                .contains("CASE t.transaction_type WHEN 'PURCHASE' THEN 0 WHEN 'TRANSFER' THEN 1 "
                        + "WHEN 'PAYMENT' THEN 2 ELSE 3 END"));
        verify(jdbcTemplate).query(contains("LEFT JOIN clients c ON c.id = l.client_id"),
                any(RowMapper.class));
    }
}
