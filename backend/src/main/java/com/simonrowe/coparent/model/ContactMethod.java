package com.simonrowe.coparent.model;

/**
 * One phone number or email address of a contact.
 *
 * @param label what it is, such as {@code Mobile} or {@code Office}, or null
 * @param value the number or address, as the parent wrote it
 */
public record ContactMethod(String label, String value) {
}
