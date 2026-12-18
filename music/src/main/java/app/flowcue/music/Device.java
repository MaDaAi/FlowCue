package app.flowcue.music;

public record Device(String id, String name, String type, boolean active, boolean restricted, Integer volumePercent) {
    public Device {
        name = MetadataSanitizer.text(name, 100);
        type = MetadataSanitizer.text(type, 40);
    }

    @Override
    public String toString() {
        return name + (type == null ? "" : " (" + type + ")") + (active ? " - active" : "");
    }
}
