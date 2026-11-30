package com.resqnet.server.persistence;

import java.sql.SQLException;

/** Unexpected database failure (bug or infrastructure problem), never shown in detail to clients. */
public class DataAccessException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public DataAccessException(String message, SQLException cause) {
        super(message, cause);
    }
}
