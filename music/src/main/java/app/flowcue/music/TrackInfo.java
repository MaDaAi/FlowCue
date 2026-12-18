package app.flowcue.music;

/** Track metadata from a provider. All fields are sanitized: external metadata is untrusted. */
public record TrackInfo(String uri, String name, String artists, String album, String artworkUrl, long durationMs,
                        String externalUrl) {
    public TrackInfo {
        name = MetadataSanitizer.text(name, 200);
        artists = MetadataSanitizer.text(artists, 200);
        album = MetadataSanitizer.text(album, 200);
        artworkUrl = MetadataSanitizer.httpsUrl(artworkUrl);
        externalUrl = MetadataSanitizer.httpsUrl(externalUrl);
        durationMs = Math.max(0, durationMs);
    }
}
