package android.net;

import android.os.Parcel;
import java.util.Collections;
import java.util.List;

/** Uri minimal pour les tests JVM (le constructeur d'Uri n'est visible que dans ce paquet). */
public final class TestUri extends Uri {
    private final String s;
    public TestUri(String s) { this.s = s; }
    @Override public Builder buildUpon() { return null; }
    @Override public String getAuthority() { return null; }
    @Override public String getEncodedAuthority() { return null; }
    @Override public String getEncodedFragment() { return null; }
    @Override public String getEncodedPath() { return null; }
    @Override public String getEncodedQuery() { return null; }
    @Override public String getEncodedSchemeSpecificPart() { return s; }
    @Override public String getEncodedUserInfo() { return null; }
    @Override public String getFragment() { return null; }
    @Override public String getHost() { return null; }
    @Override public String getLastPathSegment() { return null; }
    @Override public String getPath() { return null; }
    @Override public List<String> getPathSegments() { return Collections.emptyList(); }
    @Override public int getPort() { return -1; }
    @Override public String getQuery() { return null; }
    @Override public String getScheme() { return "content"; }
    @Override public String getSchemeSpecificPart() { return s; }
    @Override public String getUserInfo() { return null; }
    @Override public boolean isHierarchical() { return false; }
    @Override public boolean isRelative() { return false; }
    @Override public String toString() { return "content:" + s; }
    @Override public boolean equals(Object o) { return o instanceof TestUri && ((TestUri) o).s.equals(s); }
    @Override public int hashCode() { return s.hashCode(); }
    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(Parcel dest, int flags) { }
    @Override public int compareTo(Uri other) { return toString().compareTo(other.toString()); }
}
