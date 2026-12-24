CREATE TABLE IF NOT EXISTS clients (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    member_id VARCHAR(64) NOT NULL DEFAULT '',
    korean_name VARCHAR(64) NOT NULL,
    surname VARCHAR(64)NOT NULL DEFAULT '',
    given_name VARCHAR(64) NOT NULL DEFAULT '',
    middle_name VARCHAR(64) DEFAULT '',
    phone1 VARCHAR(64) NOT NULL DEFAULT '',
    phone2 VARCHAR(64) NOT NULL DEFAULT '',
    street_1 VARCHAR(256) NOT NULL DEFAULT '',
    street_2 VARCHAR(256) NOT NULL DEFAULT '',
    city VARCHAR(64) NOT NULL DEFAULT '',
    state VARCHAR(64) NOT NULL DEFAULT '',
    zip_code VARCHAR(64) NOT NULL DEFAULT '',
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    deleted_date DATE
);
ALTER TABLE clients ALTER COLUMN middle_name DROP NOT NULL;

CREATE TABLE IF NOT EXISTS lots (
    lot_number INTEGER PRIMARY KEY,
    client_id UUID REFERENCES clients(id),
    transferred_from UUID DEFAULT NULL REFERENCES clients(id),
    transfer_date DATE DEFAULT NULL,
    price NUMERIC(12, 2) NOT NULL DEFAULT 700.00,
    paid_in_full BOOLEAN NOT NULL DEFAULT FALSE,
    information TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS transactions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    client_id UUID REFERENCES clients(id),
    transaction_type TEXT NOT NULL,
    lot_number INTEGER NOT NULL REFERENCES lots(lot_number),
    transaction_to UUID REFERENCES clients(id),
    amount NUMERIC(12, 2) NOT NULL DEFAULT 0,
    method TEXT,
    transaction_date DATE NOT NULL,
    memo TEXT NOT NULL DEFAULT ''
);

ALTER TABLE transactions ADD COLUMN IF NOT EXISTS transaction_to UUID REFERENCES clients(id);

CREATE INDEX IF NOT EXISTS idx_lots_client_id ON lots(client_id);
CREATE INDEX IF NOT EXISTS idx_transactions_client_id ON transactions(client_id);
CREATE INDEX IF NOT EXISTS idx_transactions_lot_number ON transactions(lot_number);
CREATE INDEX IF NOT EXISTS idx_transactions_transaction_to ON transactions(transaction_to);

/*
Ownership reconciliation is disabled at startup to avoid overwriting lot assignments on every
application launch. Normal transaction create, edit, delete, and transaction CSV workflows update
lot ownership. Run this manually only when intentionally repairing assignments from transaction
history, after reviewing the data and backing up the database.

WITH ownership_events AS (
    SELECT lot_number, transaction_type, client_id, transaction_to, transaction_date, id,
           ROW_NUMBER() OVER (
               PARTITION BY lot_number
               ORDER BY transaction_date DESC,
                        CASE WHEN transaction_type = 'TRANSFER' THEN 2
                             WHEN transaction_type = 'CANCEL' THEN 1 ELSE 0 END DESC,
                        id DESC
           ) AS event_rank
    FROM transactions
    WHERE transaction_type IN ('PURCHASE', 'CANCEL')
       OR (transaction_type = 'TRANSFER' AND client_id IS NOT NULL AND transaction_to IS NOT NULL)
),
latest_transfers AS (
    SELECT DISTINCT ON (lot_number)
           lot_number, client_id AS transferred_from, transaction_date AS transfer_date
    FROM transactions
    WHERE transaction_type = 'TRANSFER'
      AND client_id IS NOT NULL
      AND transaction_to IS NOT NULL
    ORDER BY lot_number, transaction_date DESC, id DESC
)
UPDATE lots AS lot
SET client_id = CASE owner_event.transaction_type
                    WHEN 'PURCHASE' THEN owner_event.client_id
                    WHEN 'TRANSFER' THEN owner_event.transaction_to
                    ELSE NULL
                END,
    transferred_from = latest_transfer.transferred_from,
    transfer_date = latest_transfer.transfer_date
FROM ownership_events AS owner_event
LEFT JOIN latest_transfers AS latest_transfer USING (lot_number)
WHERE owner_event.event_rank = 1
  AND lot.lot_number = owner_event.lot_number
  AND (
      lot.client_id IS DISTINCT FROM CASE owner_event.transaction_type
                                         WHEN 'PURCHASE' THEN owner_event.client_id
                                         WHEN 'TRANSFER' THEN owner_event.transaction_to
                                         ELSE NULL
                                     END
      OR lot.transferred_from IS DISTINCT FROM latest_transfer.transferred_from
      OR lot.transfer_date IS DISTINCT FROM latest_transfer.transfer_date
  );
*/
