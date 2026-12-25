package dev.example.seasoncycle.domain;

/** Which channels announce a season transition; each is independently disableable. */
public record AnnounceSettings(boolean chat, boolean title, boolean sound) {

    public static final AnnounceSettings NONE = new AnnounceSettings(false, false, false);
}
