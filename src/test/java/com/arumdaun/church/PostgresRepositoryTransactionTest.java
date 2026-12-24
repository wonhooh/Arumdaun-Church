package com.arumdaun.church;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PostgresRepositoryTransactionTest {
    private static final UUID ORIGINAL_CLIENT_ID =
            UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID CURRENT_CLIENT_ID =
            UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID TRANSACTION_ID =
            UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final LocalDate TRANSACTION_DATE = LocalDate.of(2026, 11, 7);

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final PostgresRepository repository = new PostgresRepository(jdbcTemplate, new ObjectMapper());

    @Test
    @SuppressWarnings("unchecked")
    void deletesClientTransactionUsingOnlyTheLookupPlaceholders() throws Exception {
        ResultSet transactionRow = mock(ResultSet.class);
        when(transactionRow.getInt("lot_number")).thenReturn(238);
        when(transactionRow.getString("transaction_type")).thenReturn("PAYMENT");
        when(transactionRow.getObject("client_id", UUID.class)).thenReturn(ORIGINAL_CLIENT_ID);
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(transactionRow, 0));
        }).when(jdbcTemplate).query(contains("SELECT lot_number, transaction_type, client_id"),
                any(RowMapper.class), any(Object[].class));
        doAnswer(invocation -> {
            ResultSet resultSet = mock(ResultSet.class);
            when(resultSet.next()).thenReturn(false);
            return ((ResultSetExtractor<?>) invocation.getArgument(1)).extractData(resultSet);
        }).when(jdbcTemplate).query(anyString(), any(ResultSetExtractor.class), any(Object[].class));
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(1);

        repository.deleteClientTransaction(ORIGINAL_CLIENT_ID, TRANSACTION_ID);

        org.mockito.ArgumentCaptor<Object[]> lookupArguments =
                org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).query(contains("SELECT lot_number, transaction_type, client_id"),
                any(RowMapper.class), lookupArguments.capture());
        assertEquals(3, lookupArguments.getValue().length);
        verify(jdbcTemplate).update(contains("DELETE FROM transactions"), any(Object[].class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void allowsEditingOriginalPurchaseAmountAfterLotTransferWithoutChangingLotPriceOrCurrentOwner() throws Exception {
        when(jdbcTemplate.queryForObject(contains("SELECT client_id FROM lots"), eq(UUID.class),
                any(Object[].class))).thenReturn(CURRENT_CLIENT_ID);
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(1);

        ResultSet previousTransaction = mock(ResultSet.class);
        when(previousTransaction.getInt("lot_number")).thenReturn(260);
        when(previousTransaction.getString("transaction_type")).thenReturn("PURCHASE");
        when(previousTransaction.getObject("client_id", UUID.class)).thenReturn(ORIGINAL_CLIENT_ID);
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(previousTransaction, 0));
        }).when(jdbcTemplate).query(contains("SELECT lot_number, transaction_type, client_id"),
                any(RowMapper.class), any(Object[].class));

        doAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            ResultSetExtractor<?> extractor = invocation.getArgument(1);
            ResultSet resultSet = mock(ResultSet.class);
            when(resultSet.next()).thenReturn(true, false);
            if (sql.contains("SELECT price FROM lots")) {
                when(resultSet.getBigDecimal("price")).thenReturn(new BigDecimal("1000"));
            } else if (sql.contains("SELECT transaction_type, client_id, transaction_to")) {
                when(resultSet.getString("transaction_type")).thenReturn("TRANSFER");
                when(resultSet.getObject("client_id", UUID.class)).thenReturn(ORIGINAL_CLIENT_ID);
                when(resultSet.getObject("transaction_to", UUID.class)).thenReturn(CURRENT_CLIENT_ID);
            } else {
                when(resultSet.getObject("client_id", UUID.class)).thenReturn(ORIGINAL_CLIENT_ID);
                when(resultSet.getDate("transaction_date")).thenReturn(Date.valueOf(TRANSACTION_DATE));
            }
            return extractor.extractData(resultSet);
        }).when(jdbcTemplate).query(anyString(), any(ResultSetExtractor.class), any(Object[].class));

        CemeteryController.ClientRequest client = new CemeteryController.ClientRequest(
                ORIGINAL_CLIENT_ID, null, "김민수", "Kim", "Minsoo", null, "010-1234",
                null, null, null, null, null);
        CemeteryController.TransactionRequest transaction = new CemeteryController.TransactionRequest(
                TRANSACTION_ID, "PURCHASE", 260, new BigDecimal("900"), TRANSACTION_DATE,
                "Cash", "Corrected purchase amount");

        repository.updateClientWithTransactions(ORIGINAL_CLIENT_ID, client, List.of(transaction));

        org.mockito.ArgumentCaptor<Object[]> transactionArguments =
                org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).update(contains("UPDATE transactions"), transactionArguments.capture());
        assertEquals(new BigDecimal("900"), transactionArguments.getValue()[3]);
        org.mockito.ArgumentCaptor<Object[]> ownershipArguments =
                org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).update(contains("SET client_id = ?, transferred_from = ?, transfer_date = ?"),
                ownershipArguments.capture());
        assertEquals(CURRENT_CLIENT_ID, ownershipArguments.getValue()[0]);
        assertEquals(ORIGINAL_CLIENT_ID, ownershipArguments.getValue()[1]);
        verify(jdbcTemplate, never()).update(contains("SET price = ?"), any(Object[].class));
        verify(jdbcTemplate, never()).update(contains("paid_in_full"), any(Object[].class));
    }
}
