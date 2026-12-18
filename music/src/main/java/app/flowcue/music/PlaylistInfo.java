package app.flowcue.music;

public record PlaylistInfo(String uri, String name, String owner, int trackCount) {
    public PlaylistInfo {
        name = MetadataSanitizer.text(name, 200);
        owner = MetadataSanitizer.text(owner, 100);
    }

    @Override
    public String toString() {
        return name;
    }
}
