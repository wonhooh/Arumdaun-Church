# Arumdaun Cemetery

Spring Boot web application for managing Arumdaun Church cemetery clients, lots, ownership, and transaction history.
See [DESIGN.md](docs/DESIGN.md) for an overview of the application architecture and data model.

## Features

- Public landing page with application health status and links to administrative pages
- HTTP Basic-authenticated client, lot, and transaction administration
- PostgreSQL storage for clients, lots, and purchase, payment, refund, cancellation, and transfer transactions
- CSV import and table editing tools for administrative data
- Individual Payment Record report in HTML and PDF formats
- Lots with Payment Questions report for assigned lots whose recorded total does not match the saved lot price
- PDF reference comparison and verification status for all 500 lots
- Shared date, phone, and currency formatting
- Swagger/OpenAPI documentation for the REST API

## Run Instructions

Requirements: JDK 25 or newer, Maven, and a running PostgreSQL instance with a `cemetery` database.

### macOS / Linux

```bash
cd /path/to/ArumdaunCemetery
chmod +x run.sh
./run.sh
```

### Windows

```bat
cd C:\path\to\ArumdaunCemetery
run.bat
```

The run scripts start the application at `http://localhost:8080`.

## Data and Configuration

The application stores clients, cemetery lots, and transaction history in PostgreSQL. By default, it connects to the `cemetery` database on `localhost:5432` as the local `wonhooh` PostgreSQL user. Configure connection and administrator credentials with environment variables:

```bash
export CEMETERY_DB_URL=jdbc:postgresql://localhost:5432/cemetery
export CEMETERY_DB_USER=wonhooh
export CEMETERY_DB_PASSWORD=your-password
export CEMETERY_ADMIN_USERNAME=admin
export CEMETERY_ADMIN_PASSWORD=your-password
```

The schema is defined in `src/main/resources/schema.sql`. Spring runs this script at startup. Its table and index creation is idempotent; it does not drop existing data or replace a general-purpose schema migration process. The ownership-reconciliation query in the script is commented out and does not run at startup.

Each transaction belongs to one lot and has one of these types: `PURCHASE`, `PAYMENT`, `REFUND`, `CANCEL`, or `TRANSFER`. A zero amount is allowed; negative transaction amounts are rejected. Transaction amounts do not set a lot's price or `paid_in_full` value. Both are maintained separately through lot administration or supported data imports. Purchase, cancellation, and transfer transactions do affect lot assignment.

## Web Pages and Reports

- `/` - Public landing page and application health status
- `/admin.html` - Administrative tables and lot editing
- `/clients-admin.html` - Client and transaction management
- `/individual-payment-report.html` - Individual Payment Record report
- `/unpaid-lots.html` - Lots with Payment Questions report
- `/lot-reference.html` - Edit and compare reviewed PDF reference values by lot
- `/lot-verification-status.html` - Verification status for all 500 lots
- `/swagger-ui/index.html` - Interactive Swagger API documentation

Administrative pages and APIs require HTTP Basic authentication. The landing page, `/api/health`, and Swagger/OpenAPI endpoints are public. The default administrator is `admin` with password `change-me`; set both administrator environment variables before deployment.

The Individual Payment Record report is also available as a PDF at `/api/admin/reports/individual-payment-record.pdf`. The HTML report and PDF are paginated in groups of ten lots. On the same date, the report orders purchases before transfers and payments.

The Lots with Payment Questions report lists assigned lots where the total of purchases and payments, less refunds, on or after the latest purchase date differs from the saved lot price. It reports the calculated total; it does not use the manually maintained `paid_in_full` flag to decide which lots to include.

PDF reference data is stored in `data/pdf-lot-reference.json` by default. Set `CEMETERY_REFERENCE_DATA_PATH` to use a different writable file location. The reference page compares only fields included in each lot's `verifiedFields` list; unreviewed OCR candidates are not authoritative. The file retains OCR candidate text, source-page numbers, and confidence separately from verified values. Comparison is read-only for PostgreSQL; remarks are retained but excluded from comparisons. A null PDF name matches an empty database name. If a blank PDF name is manually verified and the local lot is unassigned, the status page marks that lot fully verified as unassigned in both sources.

## Database Changes

Back up the database before structural changes. Update `src/main/resources/schema.sql` for new-database schema creation and keep its repeatable statements safe to run at startup. The script does not transform every older or incompatible schema; apply any required one-time conversion separately.

Lot prices and paid-in-full status are not derived from transaction amounts. The application's transaction workflows maintain lot assignment and transfer metadata. Startup does not reconcile existing lot assignments from transaction history.

## Development

Run the test suite:

```bash
mvn test
```

Build the application:

```bash
mvn package
```
