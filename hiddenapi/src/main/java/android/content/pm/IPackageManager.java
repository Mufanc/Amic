package android.content.pm;

import android.os.Binder;
import android.os.IBinder;

public interface IPackageManager {
    ApplicationInfo getApplicationInfo(String packageName, long flags, int userId);

    abstract class Stub extends Binder implements IPackageManager {
        public static IPackageManager asInterface(IBinder obj) {
            throw new RuntimeException("Stub!");
        }
    }
}
