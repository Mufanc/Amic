package android.app;

import dev.rikka.tools.refine.RefineAs;

@RefineAs(ActivityManager.class)
public class ActivityManagerHidden {

    /** requestType for assist context: only basic information. */
    public static final int ASSIST_CONTEXT_BASIC = placeholder();

    /** requestType for assist context: generate full AssistStructure. */
    public static final int ASSIST_CONTEXT_FULL = placeholder();

    /** requestType for assist context: generate full AssistStructure for autofill. */
    public static final int ASSIST_CONTEXT_AUTOFILL = placeholder();

    /** requestType for assist context: generate AssistContent but not AssistStructure. */
    public static final int ASSIST_CONTEXT_CONTENT = placeholder();

    private static int placeholder() {
        throw new RuntimeException("Stub!");
    }
}
