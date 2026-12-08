package com.corebank.common;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class IdSequence {
    @Id
    private String name;
    private long nextValue;

    protected IdSequence() {}

    IdSequence(String name, long start) {
        this.name = name;
        this.nextValue = start;
    }

    long getNextValue() { return nextValue; }
    void setNextValue(long v) { this.nextValue = v; }
}
