package com.filevault.server;

/** A client-visible failure: the message is sent back as {@code ERROR <message>}. */
final class CommandException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    CommandException(String message) {
        super(message, null, false, false); // no stack trace: this is control flow, not a bug
    }
}
