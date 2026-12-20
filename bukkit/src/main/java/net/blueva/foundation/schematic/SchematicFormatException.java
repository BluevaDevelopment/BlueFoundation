package net.blueva.foundation.schematic;

import java.io.IOException;

/** Thrown when a file is not a schematic this library can read. */
public class SchematicFormatException extends IOException {

    private static final long serialVersionUID = 1L;

    public SchematicFormatException(String message) {
        super(message);
    }
}
