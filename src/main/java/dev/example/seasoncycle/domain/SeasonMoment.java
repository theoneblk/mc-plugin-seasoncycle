package dev.example.seasoncycle.domain;

/**
 * Where a world is within its current season.
 *
 * @param day    0-based day within the season
 * @param length how many days the season lasts
 */
public record SeasonMoment(Season season, int day, int length) {
}
