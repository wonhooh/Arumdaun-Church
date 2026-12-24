# Arumdaun Cemetery

Spring Boot web application for managing Arumdaun Church cemetery lots, clients, purchases, payments, cancellations, and refunds.

## Features

- Public landing page with cemetery lot availability
- HTTP Basic-authenticated administration for lots, clients, and transactions
- PostgreSQL persistence for clients, lots, purchases, payments, cancellations, and refunds
- Admin table access for editing application data
- Admin PDF-reference comparison for verifying lot records against reviewed source data
- Individual Payment Record report in HTML and PDF formats
- Shared date, phone, and currency formatting across the web interface and reports
- Swagger/OpenAPI documentation for the REST API

## Run Instructions

### macOS / Linux

```bash
cd /Users/wonhooh/GitHub/ArumdaunCemetery
chmod +x run.sh
./run.sh
```

### Windows

```bat
cd C:\path\to\ArumdaunCemetery
run.bat
```

The application requires a Java Development Kit (JDK) 25 or newer and Maven. Start the Spring web application at `http://localhost:8080` with the run script.

## Data Persistence

The web application uses PostgreSQL. By default it connects to the `cemetery` database on
`localhost:5432` as the local `wonhooh` PostgreSQL user. Override the connection with:

```bash
export CEMETERY_DB_URL=jdbc:postgresql://localhost:5432/cemetery
export CEMETERY_DB_USER=wonhooh
export CEMETERY_DB_PASSWORD=your-password
export CEMETERY_ADMIN_USERNAME=admin
export CEMETERY_ADMIN_PASSWORD=your-password
```

The database schema is defined in `src/main/resources/schema.sql`. Spring runs this idempotent
script at startup for both new and existing databases. It creates missing tables and indexes without
dropping existing data. Keep schema creation and defaults in this single file; update it whenever
the application schema changes. The application reads clients, cemetery lots, purchases, and
payments from PostgreSQL.

## Web Pages

- `/` - Public landing page
- `/admin.html` - Administrative tables and record editing
- `/lot-reference.html` - Edit and compare structured PDF reference values by lot
- `/lot-verification-status.html` - View verified and unverified PDF fields for all 500 lots
- `/clients-admin.html` - Client management
- `/individual-payment-report.html` - Individual Payment Record report
- `/unpaid-lots.html` - Assigned lots whose saved paid-in-full status is false, with balances calculated as lot price less payments plus refunds since the latest purchase
- `/swagger-ui/index.html` - Interactive Swagger API documentation

The Individual Payment Record report is also available as a PDF at
`/api/admin/reports/individual-payment-record.pdf`. Both the HTML and PDF reports divide records
into pages of 10 lots.

PDF reference data is stored in `data/pdf-lot-reference.json` by default. Set
`CEMETERY_REFERENCE_DATA_PATH` to use a different writable file location. The reference page compares
only fields included in each lot's `verifiedFields` list; unreviewed handwriting is not treated as
authoritative. It includes all 500 lot numbers, with OCR candidate text, source-page numbers, and OCR
confidence retained separately from verified fields. Machine readings are not treated as confirmed.
Comparison is read-only for PostgreSQL, and discrepancies do not block navigation.
Remarks are retained but excluded from comparisons; a null PDF name matches an empty database name.
If a blank PDF name is manually verified and the local lot is unassigned, the status page marks that
lot fully verified as unassigned in both sources.
The public landing page links to PDF lot verification; access still requires admin credentials.

## Production Database Changes

When changing the database schema, update `src/main/resources/schema.sql` and ensure its
`CREATE TABLE IF NOT EXISTS` and `CREATE INDEX IF NOT EXISTS` statements remain safe to run on
every startup. This file defines creation for new databases; it does not transform an older,
incompatible schema. Back up existing databases before making structural changes and apply any
required one-time data conversion separately.

Startup does not reconcile lot prices or paid-in-full status from historical transactions.
Entering or correcting a purchase through the application still updates the affected lot.

The landing page displays available lots without prices and labels reserved lots as `Reserved`.
Use the `View clients` button to open the admin client page. Administration pages and APIs require
HTTP Basic authentication with the admin credentials above. The default username is `admin` and the
default password is `change-me`; set both environment variables before deployment.

## Development

Run the test suite:

```bash
mvn test
```

Build the application:

```bash
mvn package
```
