package io.github.ouse.ouserdp;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;

final class ProfileArchive {
    private static final int LIMIT = 1024 * 1024;
    static String identity(String address, String account) {
        return address.toLowerCase(java.util.Locale.ROOT) + "\n" + account.toLowerCase(java.util.Locale.ROOT);
    }

    static byte[] encode(JSONArray entries) throws Exception {
        byte[] data = new JSONObject().put("format", "OuseRDP/1").put("computers",entries)
                .toString().getBytes(StandardCharsets.UTF_8);
        read(new ByteArrayInputStream(data));
        return data;
    }

    static JSONArray read(InputStream input) throws Exception {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = input.read(buffer)) != -1;) {
            if (data.size() + n > LIMIT) throw new IOException("Too large");
            data.write(buffer,0,n);
        }
        JSONObject file = new JSONObject(data.toString("UTF-8"));
        if (!"OuseRDP/1".equals(file.getString("format"))) throw new IOException("Unsupported format");
        JSONArray entries = file.getJSONArray("computers");
        if (entries.length() > 500) throw new IOException("Too many profiles");
        for (int i=0; i<entries.length(); i++) {
            JSONObject entry = entries.getJSONObject(i);
            String user = entry.getString("user"), host = entry.getString("address");
            if (host.length() > 512 || ConnectionsActivity.parseAddress(host) == null
                    || user.length() > 256 || user.substring(user.indexOf('\\')+1).trim().isEmpty()
                    || user.contains("\n") || user.contains("\r") || entry.optString("group","").length() > 32)
                throw new IOException("Invalid profile");
        }
        return entries;
    }
}
