package android.content.res;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

public class AssetManager {
    private final File root;

    public AssetManager(File root) {
        this.root = root;
    }

    public File harnessFile(String p) {
        return new File(root, p);
    }

    public InputStream open(String p) throws IOException {
        return new java.io.BufferedInputStream(new FileInputStream(new File(root, p)));
    }

    public AssetFileDescriptor openFd(String p) throws IOException {
        if (!new File(root, p).isFile()) {
            throw new FileNotFoundException(p);
        }
        return new AssetFileDescriptor(p);
    }
}
