package android.view;

public class Window {
    private final WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
    private final View decor = new View(null);

    public void addFlags(int f) {
    }

    public WindowManager.LayoutParams getAttributes() {
        return lp;
    }

    public void setAttributes(WindowManager.LayoutParams p) {
    }

    public View getDecorView() {
        return decor;
    }
}
