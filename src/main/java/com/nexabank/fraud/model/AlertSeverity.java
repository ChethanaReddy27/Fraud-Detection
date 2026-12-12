package com.nexabank.fraud.model;

public enum AlertSeverity {
    LOW(1),
    MEDIUM(3),
    HIGH(5);

    private final int points;

    AlertSeverity(int points) {
        this.points = points;
    }

    public int getPoints() {
        return points;
    }
}
