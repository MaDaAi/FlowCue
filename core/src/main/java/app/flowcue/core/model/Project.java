package app.flowcue.core.model;

import java.time.Instant;

public record Project(long id, String name, String color, String description, boolean archived, Instant createdAt) {
    public Project {
        name = Validation.requireName(name, "Project name", 80);
        color = Validation.optionalColor(color);
        description = Validation.optionalText(description, 500);
    }

    public Project withId(long newId) {
        return new Project(newId, name, color, description, archived, createdAt);
    }

    @Override
    public String toString() {
        return name;
    }
}
