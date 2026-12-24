# Arumdaun Church Cemetery Development Log

**Last updated:** 2026-12-24

This log describes the implementation currently in the repository. The runnable application is a Spring Boot web application; earlier Swing-specific notes do not describe the current application.

Keep this file aligned with shipped behavior, and distinguish current implementation details from historical changes.

## Application

- Java 25+ and Spring Boot backend with static HTML, CSS, and JavaScript pages.
- PostgreSQL persistence for clients, lots, and transactions.
- Spring `JdbcTemplate` repository layer with JSON REST endpoints.
- HTTP Basic authentication for administration.
- OpenAPI/Swagger documentation and HTML/PDF reporting.

See [README.md](../README.md) for setup and [DESIGN.md](DESIGN.md) for the architecture and data model.

## Current Features

- Administer clients, cemetery lots, and transaction history through `/admin.html` and `/clients-admin.html`.
- Import supported administrative tables from CSV.
- Record `PURCHASE`, `PAYMENT`, `REFUND`, `CANCEL`, and `TRANSFER` transactions.
- View an Individual Payment Record in HTML or PDF.
- Review Lots with Payment Questions: assigned lots whose calculated transaction total differs from their saved price.
- Maintain and compare reviewed PDF lot-reference data; view verification status for lots 1–500.
- Use shared date, phone, and currency formatting across the interface and reports.

The public landing page (`/`) reports application health and links to the administrative pages. The application health endpoint is `/api/health`.

## Current Data Model and Business Rules

- `clients` stores client identity and contact information, including soft-deletion state.
- `lots` stores current assignment, transfer metadata, price, `paid_in_full`, and lot information.
- `transactions` is the financial and ownership event history. Each row refers to one lot and may identify a receiving client through `transaction_to`.
- Purchase transactions assign lots; cancellation clears the assignment; transfers change the assignment and preserve transfer details.
- Lot price and `paid_in_full` are maintained independently of transaction amounts. Purchase amounts do not update either field.
- Zero transaction amounts are accepted; negative amounts are rejected.
- Application transaction workflows maintain lot assignment and transfer metadata. The ownership-reconciliation query in the startup schema is commented out; startup does not reconstruct assignments from transaction history.
- Client records are soft-deleted so historical transactions can be retained.

## Reports

### Individual Payment Record

- Available at `/individual-payment-report.html` and `/api/admin/reports/individual-payment-record.pdf`.
- Shows lot, client, saved price, up to four purchase/payment/transfer entries, paid-in-full status, and remarks.
- Records on the same date are ordered Purchase, Transfer, Payment.
- Additional transactions, lot information, and other transaction details are retained in remarks.
- The HTML report and PDF are paginated in groups of ten lots.
- In the HTML report, lot, client, and transaction links support navigation to the corresponding administration views.

### Lots with Payment Questions

- The page is `/unpaid-lots.html`; its API is `/api/admin/reports/unpaid-lots`.
- Includes assigned lots where purchases plus payments minus refunds, on or after the latest purchase date, do not equal the saved lot price.
- All transactions on the latest purchase date are included, regardless of transaction ID ordering.
- The calculated total is shown; the report does not filter on `paid_in_full`.

## PDF Lot Reference

- Reference records are stored in `data/pdf-lot-reference.json` by default. `CEMETERY_REFERENCE_DATA_PATH` can select another writable path.
- Each record can store verified values, source-page information, remarks, and OCR candidates.
- Comparisons use only fields marked in `verifiedFields`. OCR candidates are not treated as confirmed values, and remarks are excluded from comparison.
- Comparison reads PostgreSQL without changing operational records. Reference-file writes validate data and use atomic replacement where supported.

## Persistence, Startup, and Security

- `src/main/resources/schema.sql` runs at application startup. Table and index creation is repeatable, but the script is not a general versioned migration system for incompatible existing schemas. Its ownership-reconciliation query is commented out and does not execute.
- Database defaults are `jdbc:postgresql://localhost:5432/cemetery`, user `wonhooh`, and an empty password. Configure them with `CEMETERY_DB_URL`, `CEMETERY_DB_USER`, and `CEMETERY_DB_PASSWORD`.
- The administrator account is in memory and uses `CEMETERY_ADMIN_USERNAME` / `CEMETERY_ADMIN_PASSWORD`. Defaults are `admin` / `change-me`; override them before deployment.
- The landing page, health endpoint, and Swagger/OpenAPI pages are public. Administrative pages, `/api/admin/**`, and `/api/clients` require the `ADMIN` role.
- The application defaults to port 8080; `SERVER_PORT` overrides it.

## Development Commands

Run the application:

```bash
./run.sh
```

On Windows:

```bat
run.bat
```

Run tests and build:

```bash
mvn test
mvn package
```
