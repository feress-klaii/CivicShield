package com.civicshield.cases.security;

/** Who is calling: a user id, or a service name when the role is SERVICE. */
public record AuthenticatedPrincipal(String subject, String role) {
}