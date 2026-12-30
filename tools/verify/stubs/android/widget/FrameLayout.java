package android.widget;

import android.content.Context;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

public class FrameLayout extends View {
    public final List<View> harnessKids = new ArrayList<View>();

    public FrameLayout(Context c) {
        super(c);
    }

    public void addView(View v) {
        harnessKids.add(v);
    }
}
