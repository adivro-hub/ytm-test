package android.support.v4.os;

import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Parcelable;

/** Parcel shape of androidx's ResultReceiver: a binder implementing android.support.v4.os.IResultReceiver.send(int, Bundle). */
public class ResultReceiver implements Parcelable {
    public interface Listener { void onResult(int code, Bundle data); }
    static final String DESCRIPTOR = "android.support.v4.os.IResultReceiver";
    final IBinder binder;

    public ResultReceiver(final ClassLoader loader, final Listener l) {
        binder = new Binder() {
            @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
                if (code == IBinder.FIRST_CALL_TRANSACTION) {
                    data.enforceInterface(DESCRIPTOR);
                    int rc = data.readInt();
                    Bundle b = data.readInt() != 0 ? Bundle.CREATOR.createFromParcel(data) : null;
                    if (b != null) b.setClassLoader(loader);
                    l.onResult(rc, b);
                    return true;
                }
                if (code == INTERFACE_TRANSACTION) { reply.writeString(DESCRIPTOR); return true; }
                return false;
            }
        };
    }
    ResultReceiver(Parcel in) { binder = in.readStrongBinder(); }
    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(Parcel out, int f) { out.writeStrongBinder(binder); }
    public static final Creator<ResultReceiver> CREATOR = new Creator<ResultReceiver>() {
        @Override public ResultReceiver createFromParcel(Parcel in) { return new ResultReceiver(in); }
        @Override public ResultReceiver[] newArray(int n) { return new ResultReceiver[n]; }
    };
}
