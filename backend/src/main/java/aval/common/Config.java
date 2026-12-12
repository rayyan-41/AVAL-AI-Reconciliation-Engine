package aval.common;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Loads aval.properties from the classpath, falling back to the working directory. */
public final class Config {

    private Config() {}

    public static Properties load() throws IOException {
        Properties props = new Properties();
        try (InputStream classpathStream = Config.class.getResourceAsStream("/aval.properties")) {
            if (classpathStream != null) {
                props.load(classpathStream);
                return props;
            }
        }
        File externalFile = new File("aval.properties");
        if (externalFile.exists()) {
            try (InputStream fileStream = new FileInputStream(externalFile)) {
                props.load(fileStream);
                return props;
            }
        }
        throw new IOException(
            "aval.properties not found. Copy aval.properties.template to aval.properties and fill in your values."
        );
    }

    public static String require(Properties config, String key) {
        String value = config.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required configuration key: " + key);
        }
        return value;
    }
}
