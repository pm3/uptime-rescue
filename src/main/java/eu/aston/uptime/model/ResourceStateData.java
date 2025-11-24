package eu.aston.uptime.model;

import io.micronaut.core.annotation.Introspected;

@Introspected
public record ResourceStateData(String name, String description, String type, int running, boolean pending) {
}
