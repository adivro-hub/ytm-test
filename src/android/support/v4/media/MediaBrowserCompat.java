package android.support.v4.media;

import android.media.MediaDescription;
import android.os.Parcel;
import android.os.Parcelable;

/** Only the parcel shape of androidx's MediaBrowserCompat.MediaItem (same class name), to read YouTube Music's search results. */
public class MediaBrowserCompat {
    public static class MediaItem implements Parcelable {
        public int flags;
        public MediaDescription description;
        MediaItem(Parcel in) { flags = in.readInt(); description = MediaDescription.CREATOR.createFromParcel(in); }
        public boolean playable() { return (flags & 2) != 0; }
        public boolean browsable() { return (flags & 1) != 0; }
        @Override public int describeContents() { return 0; }
        @Override public void writeToParcel(Parcel out, int f) { out.writeInt(flags); description.writeToParcel(out, f); }
        public static final Creator<MediaItem> CREATOR = new Creator<MediaItem>() {
            @Override public MediaItem createFromParcel(Parcel in) { return new MediaItem(in); }
            @Override public MediaItem[] newArray(int n) { return new MediaItem[n]; }
        };
    }
}
