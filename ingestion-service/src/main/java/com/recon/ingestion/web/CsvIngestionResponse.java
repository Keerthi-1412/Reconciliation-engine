package com.recon.ingestion.web;

import com.recon.ingestion.csv.CsvTransactionParser.RowError;

import java.util.List;

// Result of a CSV upload with counts and per-row errors
public record CsvIngestionResponse(int received, int published, List<RowError> errors) {
}
