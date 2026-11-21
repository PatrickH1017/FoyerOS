package com.foyeros.registry;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when a unit, resident or door does not exist in the signed-in person's building. Spring turns
 * it into a 404 page. Another building's record gets the same 404 as a missing one, so nobody can
 * learn that a record exists by trying its id.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
