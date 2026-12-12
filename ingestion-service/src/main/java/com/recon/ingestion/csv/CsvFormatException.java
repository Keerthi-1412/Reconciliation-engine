package com.recon.ingestion.csv;

// Raised when the whole file is unusable, not just one row
public class CsvFormatException extends RuntimeException {

    public CsvFormatException(String message) {
        super(message);
    }
}
