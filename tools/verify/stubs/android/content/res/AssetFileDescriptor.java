package android.content.res;

public class AssetFileDescriptor {
    public final String harnessName;

    public AssetFileDescriptor(String n) {
        harnessName = n;
    }

    public void close() throws java.io.IOException {
    }
}
