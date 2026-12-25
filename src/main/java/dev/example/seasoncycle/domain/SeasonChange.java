package dev.example.seasoncycle.domain;

/** A world's season before and after a change. The two are equal when the season did not change. */
public record SeasonChange(Season from, Season to) {

    public boolean changed() {
        return from != to;
    }
}
