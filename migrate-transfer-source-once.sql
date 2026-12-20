DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'transactions'
          AND column_name = 'transaction_from'
    ) THEN
        UPDATE transactions
        SET client_id = transaction_from
        WHERE transaction_type = 'TRANSFER'
          AND transaction_from IS NOT NULL;

        ALTER TABLE transactions DROP COLUMN transaction_from;
    END IF;
END;
$$;
