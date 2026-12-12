# Reconciliation Engine

A small set of Spring Boot services that take transactions from different sources and check whether they agree with each other.

The idea came from how reconciliation works in banks and similar places. The same payment shows up in the core banking system, the accounting ledger and maybe an old Oracle export, and someone has to check that the amount, currency and account all line up. This project automates that check. Every source sends its copy of a transaction, the engine compares them, and anything that does not match gets flagged and turned into an alert.

## How it works

There are four services, and they talk to each other through Kafka.

The ingestion service is the entry point. It accepts transactions as JSON or as a CSV upload, and it also polls a legacy Oracle table for rows that have not been processed yet. Everything it receives goes onto the raw.transactions topic in the same format.

The reconciliation engine reads from raw.transactions and saves each record in Postgres. Whenever a new record arrives it looks at every record with the same transaction id. With only one source the result stays PENDING. With two or more it compares them against each other and marks the transaction MATCHED or DISCREPANCY. Amounts are allowed to differ by a small tolerance (0.01 by default), but currency and account id have to be exactly the same. Discrepancies are also published to the discrepancies topic.

The alert service listens on the discrepancies topic and keeps the latest alert for each transaction in memory.

The reporting service reads the results table and gives a summary by status, or a list of transactions for a given status.

More detail on the design choices is in docs/architecture.md.

## Stack

Java 17, Spring Boot 3, Maven multi module build, Kafka in KRaft mode, PostgreSQL 16 for the reconciliation data, Oracle Free 23c as the legacy source, Docker Compose to run everything locally and Testcontainers for the integration tests.

## Running it locally

You need Docker with Compose. JDK 17 and Maven are only needed if you want to build outside Docker.

```bash
git clone https://github.com/Keerthi-1412/Reconciliation-engine.git
cd Reconciliation-engine
cp .env.example .env
docker-compose up --build
```

Oracle takes a while on the first start. Once everything is up you can check each service:

```bash
curl http://localhost:8081/health
curl http://localhost:8082/health
curl http://localhost:8083/health
curl http://localhost:8084/health
```

Ports are 8081 for ingestion, 8082 for reconciliation, 8083 for alerts and 8084 for reporting. Each one also exposes the usual /actuator/health.

## Trying it out

Send the same transaction from two sources with different amounts:

```bash
curl -X POST http://localhost:8081/transactions -H "Content-Type: application/json" \
  -d '{"transactionId":"TXN-1","sourceSystem":"BANKING","accountId":"ACC-1","amount":100.00,"currency":"USD","occurredAt":"2026-07-06T10:00:00Z"}'

curl -X POST http://localhost:8081/transactions -H "Content-Type: application/json" \
  -d '{"transactionId":"TXN-1","sourceSystem":"ACCOUNTING","accountId":"ACC-1","amount":150.00,"currency":"USD","occurredAt":"2026-07-06T10:00:00Z"}'
```

Then look at what happened:

```bash
curl http://localhost:8082/reconciliation/TXN-1
curl http://localhost:8083/alerts
curl http://localhost:8084/reports/summary
curl "http://localhost:8084/reports/transactions?status=DISCREPANCY"
```

## CSV upload

You can also upload a whole file to POST /transactions/csv as a multipart field called file. The first line has to be a header. Columns are matched by name so the order does not matter. The required ones are transactionId, accountId, amount, currency and occurredAt. sourceSystem is optional and defaults to CSV_IMPORT.

```bash
curl -F "file=@transactions.csv" http://localhost:8081/transactions/csv
```

```csv
transactionId,accountId,amount,currency,occurredAt
TXN-1,ACC-1,100.50,USD,2026-07-06T10:00:00Z
```

A bad row does not fail the upload. Good rows are published and the response tells you which lines were skipped and why:

```json
{"received":2,"published":1,"errors":[{"line":3,"message":"amount must be positive: '-5.00'"}]}
```

## Tests

The integration tests start real Postgres, Oracle and Kafka containers through Testcontainers, so Docker has to be running.

```bash
mvn verify
mvn verify -pl ingestion-service
```

## Project layout

ingestion-service, reconciliation-engine, alert-service and reporting-service each have their own pom.xml and Dockerfile. The root pom.xml ties them together, docker-compose.yml runs the full stack and docs holds the architecture notes.

## Things I would add next

Persisting alerts instead of keeping them in memory, configurable matching rules per source, and a proper deployment setup. The services already expose health endpoints, so moving them to something like AWS or OpenShift should mostly be a packaging exercise.
