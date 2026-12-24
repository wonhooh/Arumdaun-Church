# Application Design

This document describes the current implementation of the Arumdaun Cemetery application.

## Architecture

The browser UI is served as static HTML, CSS, and JavaScript by Spring Boot. The pages call JSON REST endpoints for administrative data and reports. The application uses PostgreSQL for operational records and a separate versioned JSON file for PDF-reference review data.

```mermaid
flowchart LR
    Browser[Browser UI<br/>Static HTML and JavaScript]
    Security[Spring Security<br/>HTTP Basic]
    API[CemeteryController<br/>PdfReferenceController]
    Repository[PostgresRepository<br/>JdbcTemplate]
    Database[(PostgreSQL)]
    PdfService[IndividualPaymentReportPdfService]
    ReferenceStore[PdfReferenceStore]
    ReferenceFile[(Versioned JSON file)]

    Browser -->|HTTP and JSON| Security
    Security --> API
    API --> Repository
    Repository --> Database
    API --> PdfService
    API --> ReferenceStore
    ReferenceStore --> ReferenceFile
```

`CemeteryController` handles client, lot, transaction, table-import, and report endpoints. It validates request data and delegates PostgreSQL queries and updates to `PostgresRepository`, which uses Spring's `JdbcTemplate` and SQL. `CemeterySystem` and its domain objects are used to assemble and represent loaded application data. `IndividualPaymentReportPdfService` renders the report as PDF.

`PdfReferenceController` coordinates reference-data edits and comparisons. `PdfReferenceStore` reads and writes the versioned JSON file; it compares only verified reference fields with a read-only snapshot from PostgreSQL.

## User Interface and API

The UI is a set of static pages under `src/main/resources/static`. Pages use browser `fetch` calls rather than a separate frontend server or client-side framework. `display-format.js` shares date, phone, and currency formatting.

The REST API is implemented in `CemeteryController` and `PdfReferenceController`. Administrative routes are primarily under `/api/admin/`; `/api/clients` is also administrator-protected. The API includes client and lot editing, transaction history, CSV table imports, payment reports, and PDF-reference operations. OpenAPI metadata is exposed through Swagger UI.

The individual payment report returns one lot per report row, with transaction details and remarks. The PDF renderer paginates the report in groups of ten lots. The Lots with Payment Questions report is rendered in the browser from `/api/admin/reports/unpaid-lots`.

## Operational Data Model

The relational schema is defined in `src/main/resources/schema.sql`:

- **`clients`** stores names, member IDs, contact details, and soft-deletion state.
- **`lots`** stores the lot number, current client assignment, transfer metadata, saved price, manually maintained `paid_in_full` status, and other information.
- **`transactions`** stores the transaction ledger. Each row references one lot and records a type, date, amount, method, memo, and client. `transaction_to` records the receiving client for transfers.

The supported transaction types are `PURCHASE`, `PAYMENT`, `REFUND`, `CANCEL`, and `TRANSFER`. Transaction amounts may be zero but cannot be negative. A purchase does not set a lot's price or paid-in-full status: those values are edited separately. Purchase, cancellation, and transfer transactions update the lot's current assignment through application workflows. The ownership-reconciliation query in `schema.sql` is commented out, so startup does not recalculate assignments from transaction history.

The payment-question report considers assigned lots and calculates purchases plus payments minus refunds from the latest purchase date onward, including all transactions on that date. It lists lots whose calculated amount differs from the saved lot price. The manually maintained `paid_in_full` flag does not control report inclusion.

## PDF Reference Data

Reference records are stored separately from operational data in a versioned JSON file (default: `data/pdf-lot-reference.json`). Each lot record can retain a source page, verified fields, remarks, and OCR candidates. OCR candidates are supporting evidence only; they are not treated as verified values.

The comparison checks only fields marked verified. It compares name, price, payments, and paid-in-full values against PostgreSQL; remarks are stored but excluded from comparison. The comparison does not modify operational records. Saves validate the record and replace the JSON file atomically when the filesystem supports atomic moves.

## Security and Configuration

Spring Security uses HTTP Basic authentication and an in-memory administrator account. The landing page, health endpoint, and Swagger/OpenAPI pages are public; administrative pages, `/api/admin/**`, and `/api/clients` require the `ADMIN` role. Default credentials are `admin` / `change-me` and must be overridden for deployment.

Important configuration properties and environment variables:

| Setting | Environment variable | Default |
| --- | --- | --- |
| HTTP port | `SERVER_PORT` | `8080` |
| PostgreSQL URL | `CEMETERY_DB_URL` | `jdbc:postgresql://localhost:5432/cemetery` |
| PostgreSQL user | `CEMETERY_DB_USER` | `wonhooh` |
| PostgreSQL password | `CEMETERY_DB_PASSWORD` | Empty |
| Administrator user | `CEMETERY_ADMIN_USERNAME` | `admin` |
| Administrator password | `CEMETERY_ADMIN_PASSWORD` | `change-me` |
| PDF reference file | `CEMETERY_REFERENCE_DATA_PATH` | `data/pdf-lot-reference.json` |

The application requires Java 25 or newer, Maven, and PostgreSQL. Spring runs `schema.sql` at startup. Its repeatable table/index creation is not a versioned migration strategy for arbitrary existing schemas; back up production data and handle incompatible-schema conversions separately. The commented ownership-reconciliation query is available for deliberate, reviewed repair; it is not part of normal startup.

## Key Implementation Files

- [CemeteryWebApplication.java](../src/main/java/com/arumdaun/church/CemeteryWebApplication.java) - Spring Boot entry point
- [CemeteryController.java](../src/main/java/com/arumdaun/church/CemeteryController.java) - REST API and request validation
- [PostgresRepository.java](../src/main/java/com/arumdaun/church/PostgresRepository.java) - SQL queries, persistence, and reports
- [SecurityConfig.java](../src/main/java/com/arumdaun/church/SecurityConfig.java) - public and administrator access rules
- [schema.sql](../src/main/resources/schema.sql) - PostgreSQL tables and indexes
- [PdfReferenceStore.java](../src/main/java/com/arumdaun/church/PdfReferenceStore.java) - PDF reference JSON storage and validation
- [IndividualPaymentReportPdfService.java](../src/main/java/com/arumdaun/church/IndividualPaymentReportPdfService.java) - PDF report generation
