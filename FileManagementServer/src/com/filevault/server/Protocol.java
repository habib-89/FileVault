package com.filevault.server;

/**
 * Wire-protocol constants shared by every server component.
 *
 * <p>The protocol is a simple request/response exchange on top of
 * {@link java.io.DataInputStream#readUTF()} / {@link java.io.DataOutputStream#writeUTF(String)}.
 * Requests look like {@code COMMAND arg1<US>arg2}. Replies are either
 * {@code OK [payload]}, {@code ERROR message}, or a list payload made of
 * records separated by {@link #RS} whose fields are separated by {@link #US}.
 *
 * <p>Control characters are used as separators (instead of {@code , : |}) so
 * that file names containing those characters can never corrupt a message.
 */
final class Protocol {

    /** Unit separator – splits the fields of one record / arguments of a command. */
    static final char US = '\u001F';
    /** Record separator – splits the records of a list reply. */
    static final char RS = '\u001E';

    static final String OK = "OK";
    static final String ERROR_PREFIX = "ERROR ";

    private Protocol() { }
}
