package com.arumdaun.church;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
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
    void transferRemarkIncludesTransferFromNameAndDateWithoutAmount() throws Exception {
        ResultSet lot = mock(ResultSet.class);
        when(lot.getInt("lot_number")).thenReturn(240);
        when(lot.getBigDecimal("price")).thenReturn(new BigDecimal("700"));
        when(lot.getBoolean("paid_in_full")).thenReturn(true);
        when(lot.getString("korean_name")).thenReturn("송정숙");
        when(lot.getString("given_name")).thenReturn("Jung Sook");
        when(lot.getString("middle_name")).thenReturn("");
        when(lot.getString("surname")).thenReturn("Song");
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(lot, 0));
        }).when(jdbcTemplate).query(contains("FROM lots l"), any(RowMapper.class));

        ResultSet transfer = mock(ResultSet.class);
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
        assertEquals("Transfer from 김민수 / Minsoo Kim: " + DisplayFormats.formatDate(TRANSFER_DATE),
                report.remarks());
        assertFalse(report.remarks().contains("$"));
        verify(jdbcTemplate).query(contains("LEFT JOIN clients c ON c.id = l.client_id"),
                any(RowMapper.class));
    }
}
