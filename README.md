# Core Banking App

A standalone core banking application with a configurable product builder: customer onboarding,
products for accounts, lending and deposits, arrangements driven by activities, teller cash,
funds transfers, a double-entry ledger, and close of business. It is written from scratch in Java 21 and
Spring Boot 4 and does not use or depend on any Temenos code.

## Run it

You need **JDK 21 or later**. The JDK inside `Temenos\java` is Java 11, which is too old, so install
JDK 21 (for example Eclipse Temurin 21) and set `JAVA_HOME` to it. `mvnw.cmd` uses the Maven that
ships in `Temenos\maven` (or your own if `MAVEN_HOME` is set), so no separate Maven install is needed.

```bat
cd C:\R25.02.03\CoreBankingApp
set JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21
run.bat
```

Then open http://localhost:8080 for the web screen. The H2 database console is at
http://localhost:8080/h2-console (JDBC URL `jdbc:h2:file:./data/corebank`, user `sa`, no password).

Build a jar and run the tests:

```bat
mvnw.cmd package
java -jar target\core-banking-app-0.1.0.jar
```

To use PostgreSQL instead of H2, create a `corebank` database and run with
`--spring.profiles.active=postgres` (set `DB_PASSWORD`).

> The Temenos environment also uses port 9089 and its own H2 on 9092; this app uses 8080 and its own file database, so both can run side by side.

## Maker-checker (four eyes)

Every customer, product version, arrangement activity and transaction is saved as `UNAUTHORISED` and has no effect until
a **different** user authorises it. For now the app takes the user name from the `X-User` HTTP header
(the "Signed in as" box on the web screen). Real login with roles is a next step.

## Product builder

Products are configuration, not code. The catalogue has four levels:

| Level | What it is | Example |
|---|---|---|
| Product line | Fixed set with its own behaviour | `ACCOUNTS`, `LENDING`, `DEPOSITS` |
| Product group | Products of one line built from the same properties; says which are mandatory | `PERSONAL.LOANS` uses `TERMAMOUNT, PRINCIPALINT, SCHEDULE, ARRFEE, PAYOFFFEE, LOANINSURANCE` |
| Property | Named building block made from a built-in property class | `PRINCIPALINT` (class `INTEREST`), `ARRFEE` (class `CHARGE`) |
| Product | Dated versions, each with a condition per property | `PERSONAL.LOAN` v1: rate 12%, negotiable 9..15 |

Property classes and their attributes (`GET /api/catalog/property-classes`):

| Class | Lines | Attributes |
|---|---|---|
| `TERM_AMOUNT` | Lending, Deposits | amount, termMonths, minAmount, maxAmount, minTermMonths, maxTermMonths |
| `INTEREST` | All | rate (% a year), dayBasis (ACT365, ACT360) |
| `PAYMENT_SCHEDULE` | Lending | repaymentType (ANNUITY, LINEAR, BULLET), frequencyMonths (1) |
| `CHARGE` | All | event (NEW, PAYOFF, MATURITY), amount or percentage, minimum |
| `LIMIT` | Accounts | overdraftLimit |
| `INSURANCE` | Lending | insured, insuranceType, provider, insuredCustomerId, lifeCover, lifeCoverAmount, disabilityCover, disabilityCoverAmount, premiumAmount, premiumRate, reason |

**Negotiable conditions.** Each condition lists which attributes may be changed per arrangement:
`"*"` for any value, or `"min..max"` for numbers. Anything not listed is fixed by the product.

**Versions.** A new version lists only the properties that change; the others are copied. A second
user must authorise it. New arrangements use the latest authorised version effective on their start
date; existing arrangements keep their own conditions.

**Starter catalogue** (loaded on first start, editable): `CURRENT.ACCOUNT` (overdraft 0..5000
negotiable), `SAVINGS.ACCOUNT` (3% credit interest, negotiable 0..5), `PERSONAL.LOAN` (1,000 to
50,000 over 6 to 60 months, 12% negotiable 9..15, 1% arrangement fee with a 50 minimum, 2% payoff
fee, loan insurance with a 1% premium), `FIXED.DEPOSIT` (3 to 60 months, 5% negotiable 4..6, 1%
early break fee).

## Arrangements and activities

An arrangement is a customer's contract made from a product. Each one keeps its own dated copy of
the conditions and a log of activities. Every user activity is input by one user and runs only when
a different user authorises it.

| Activity | Lines | Effect when authorised |
|---|---|---|
| `NEW` | All | Accounts: opens the account with its limit and rate. Lending: opens the loan account, builds the schedule, disburses to the settlement account, takes NEW charges and the insurance premium. Deposits: moves the amount from the settlement account into the deposit. |
| `CHANGE_CONDITION` | All | Saves a new dated condition (must be negotiable and in range). Accounts: updates rate and limit. Lending: an interest or schedule change rebuilds the instalments not yet due. |
| `REPAY` | Lending | Pays due instalments from the settlement account, interest first. |
| `PAYOFF` | Lending, Deposits | Lending: pays all remaining principal (future interest waived) plus PAYOFF charges and closes the loan. Deposits: early break with interest to date, less PAYOFF charges. |
| `CLOSE` | Accounts | Closes a zero-balance account. |
| `COLLECT` | Lending (system) | Close of business takes due instalments from the settlement account, or marks them overdue. |
| `MATURE` | Deposits (system) | Close of business pays principal plus interest (less MATURITY charges) to the settlement account. |

## Accounting engine

No module posts entries directly. Teller, transfers, arrangements (accounts, lending, deposits) and close of
business each raise an **accounting event**: an event type, the accounts playing each role, and amounts by type.
**Accounting rules** turn the event into balanced entries.

| Concept | What it is |
|---|---|
| Accounting event | e.g. `LENDING.REPAYMENT` with roles `SETTLEMENT`, `LOAN` and amounts `PRINCIPAL`, `INTEREST`. Stored with a reference, its source record and status. |
| Accounting rule | One leg per row: side, target, amount type, transaction code, funds check. Target is `ROLE:<role>`, `INTERNAL:<code>` (internal account in the event currency) or `PL:<category>`. Legs whose amount is zero are skipped. Each amount type needs as many debit as credit legs, and an amount no rule books is refused. |
| Transaction code | On every entry, with separate debit and credit wording (101 cash deposit, 200 loan disbursement, ...). |
| Entries | `ACCOUNT` entries move customer or internal account balances; `PL` entries move P&L categories (no income or expense accounts). |
| P&L category | `PL50000` loan interest, `PL51000` fees, `PL60000` credit interest, `PL61000` deposit interest. |
| GL line and mapping | Chart of accounts (assets, liabilities, equity, income, expense). Accounts map by product group, then internal code, then account category; P&L categories map directly. A mapping can name a separate line for debit balances, so overdrawn current accounts show as assets. |
| Reversal | Reverses every entry of an event at once and links the two events. Teller reversals use it. |
| Reports | Trial balance (accounts + P&L, zero per currency), GL balances, balance sheet (assets = liabilities + equity incl. current profit), P&L by GL line and category, daily journal. |

Starter events: `TELLER.CASH.DEPOSIT`, `TELLER.CASH.WITHDRAWAL`, `FT.TRANSFER`, `AA.CHARGE`, `LENDING.DISBURSE`,
`LENDING.INSURANCE.PREMIUM`, `LENDING.REPAYMENT`, `DEPOSIT.PLACEMENT`, `DEPOSIT.INTEREST`, `DEPOSIT.REPAYMENT`,
`ACCOUNT.CREDIT.INTEREST`. A new module only needs its own event type and rules:

```json
PUT /api/accounting/rules/SUSPENSE.CLEAR
[ {"side": "DEBIT",  "target": "INTERNAL:SUSPENSE",  "amountType": "AMOUNT", "transactionCode": "110"},
  {"side": "CREDIT", "target": "ROLE:BENEFICIARY",   "amountType": "AMOUNT", "transactionCode": "110"} ]
```

| Method | Path | Purpose |
|---|---|---|
| GET, PUT | `/api/accounting/rules`, `/api/accounting/rules/{eventType}` | List or replace rules |
| GET, POST | `/api/accounting/transaction-codes`, `/pl-categories`, `/gl-lines` | Reference data |
| GET, PUT | `/api/accounting/gl-mappings` | GL mapping |
| GET | `/api/accounting/events?sourceRef=&date=`, `/api/accounting/events/{ref}` | Events and their entries |
| GET | `/api/accounting/journal?date=` | All entries booked on a date |
| GET | `/api/accounting/trial-balance`, `/gl-balances`, `/balance-sheet?currency=`, `/profit-and-loss?currency=` | Reports |

## Other flows

| Flow | What happens |
|---|---|
| Customer | Input, then authorise. Authorising marks KYC as verified. |
| Teller | Cash deposit and withdrawal on current or savings accounts, with an optional charge. |
| Funds transfer | Same-currency transfer, funds checked at input and at authorisation; can be reversed. |
| Close of business | Accrues account credit interest and capitalises it at month end, runs loan collection and deposit maturity, moves the business date. |

Internal accounts are created per currency as `USD-CASH`, `USD-INSURANCE_PAYABLE` and `USD-SUSPENSE`
(any other code used in a rule is created on first use). Income and expense go to P&L categories.

## REST API

All POST requests accept an optional `X-User` header.

| Method | Path | Purpose |
|---|---|---|
| POST, PUT, GET | `/api/customers`, `/api/customers/{id}`, `/{id}/authorise`, `/{id}/reject` | Customers |
| GET | `/api/catalog/property-classes` | Built-in classes and attributes |
| GET, POST | `/api/catalog/properties`, `/api/catalog/groups`, `/api/catalog/products` | Catalogue |
| GET, POST | `/api/catalog/products/{id}/versions` | Versions; POST adds a dated version |
| POST | `/api/catalog/products/{id}/versions/{no}/authorise` · `/reject` | Approve a version |
| GET | `/api/catalog/products/{id}/effective?date=` | Version in force on a date |
| POST | `/api/arrangements` | NEW arrangement (returns the activity to authorise) |
| GET | `/api/arrangements?customerId=`, `/api/arrangements/{id}` | Enquiries |
| GET | `/api/arrangements/{id}/conditions`, `/conditions/history`, `/schedule`, `/activities` | Details |
| POST | `/api/arrangements/{id}/activities` | Input CHANGE_CONDITION, REPAY, PAYOFF or CLOSE |
| GET | `/api/arrangements/activities/pending` | Activities waiting for a second user |
| POST | `/api/arrangements/activities/{ref}/authorise` · `/reject` | Approve or reject an activity |
| GET | `/api/arrangements/preview?productId=&amount=&months=&rate=` | Loan schedule preview |
| GET | `/api/accounts`, `/api/accounts/{no}`, `/api/accounts/{no}/statement` | Ledger accounts |
| POST | `/api/accounts/{no}/restrict?restricted=true` | Posting restriction |
| POST, GET | `/api/transactions`, `/{ref}/authorise`, `/{ref}/reject`, `/{ref}/reverse` | Teller and transfers |
| GET | `/api/ledger/{ref}` | Entries of one posting |
| GET, POST | `/api/cob/date`, `/api/cob/run`, `/api/cob/run-days?days=` | Close of business |

A personal loan with a negotiated rate and loan insurance:

```json
POST /api/arrangements
{
  "productId": "PERSONAL.LOAN",
  "customerId": "100100",
  "settlementAccount": "1000000011",
  "amount": 12000,
  "termMonths": 24,
  "conditions": {
    "PRINCIPALINT": {"rate": "10.5"},
    "LOANINSURANCE": {"provider": "SAFELIFE", "lifeCover": "Y", "lifeCoverAmount": "12000",
                      "disabilityCover": "Y", "disabilityCoverAmount": "6000", "premiumAmount": "120"}
  }
}
```

A new product version that raises the loan rate from 1 January:

```json
POST /api/catalog/products/PERSONAL.LOAN/versions
{ "effectiveDate": "2027-01-01",
  "conditions": [{"propertyId": "PRINCIPALINT", "attributes": {"rate": "13", "dayBasis": "ACT365"}, "negotiable": {"rate": "10..16"}}] }
```

## Project layout

```
src/main/java/com/corebank/
  common/    audit + maker-checker base, business date, id sequences, error handling
  customer/  customers and KYC
  account/   accounts, internal (GL) accounts
  ledger/    low-level posting core: account and P&L entries, balances, statements
  accounting/  accounting engine: events, rules, transaction codes, P&L categories, GL lines and mappings, reports
  txn/       teller cash and funds transfers
  product/   product builder: lines, groups, property classes, properties, products, versions, starter catalogue
  arrangement/  arrangements, conditions, activities; engines for accounts, lending and deposits
  cob/       close of business batch, startup setup
src/main/resources/static/index.html   web screen
src/test/java/com/corebank/BankingFlowTest.java   end-to-end tests
```

## Not built yet (candidates for next phases)

Value-dated and forward entries, daily interest accruals, multi-currency with position accounts (part B of the accounting engine), login and roles, tiered and floating interest rates, cards, standing orders, payments
(SWIFT/ACH), charges and tariff setup, limits and collateral, loan penalty interest and
restructuring, delivery (statements, advices), reporting, and audit history of amendments.
