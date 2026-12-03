package android.app;

import android.os.Binder;
import android.os.IBinder;

public interface IActivityTaskManager {

    ActivityTaskManager.RootTaskInfo getFocusedRootTaskInfo();

    boolean requestAssistDataForTask(IAssistDataReceiver receiver, int taskId, String callingPackageName);

    boolean requestAssistDataForTask(IAssistDataReceiver receiver, int taskId, String callingPackageName, String callingAttributionTag);

    boolean requestAssistDataForTask(IAssistDataReceiver receiver, int taskId, String callingPackageName, String callingAttributionTag, boolean fetchStructure);

    abstract class Stub extends Binder implements IActivityTaskManager {
        public static IActivityTaskManager asInterface(IBinder obj) {
            throw new RuntimeException("Stub!");
        }
    }
}
