package org.relay.home;
import org.json.*;
import java.io.*;
import java.nio.charset.*;
import java.util.*;
/** Bounded import of RELAY's own JSON export; no mutation while parsing. */
final class OrganiserBackup {
    static List<OrganiserStore.Entry> read(InputStream in)throws IOException,JSONException{
        if(in==null)throw new IOException("File unavailable");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;
        while((n=in.read(buffer))!=-1){if(n==0)continue;if(bytes.size()+n>8*1024*1024)throw new IOException("Backup exceeds limit");bytes.write(buffer,0,n);}
        String text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())).toString();
        JSONTokener tokener=new JSONTokener(text);Object root=tokener.nextValue();if(!(root instanceof JSONObject)||tokener.nextClean()!=0)throw new IOException("Invalid backup");
        JSONObject object=(JSONObject)root;if(!Integer.valueOf(1).equals(object.opt("schema")))throw new IOException("Unknown backup schema");
        JSONArray array=object.getJSONArray("entries");if(array.length()>2000)throw new IOException("Too many entries");ArrayList<OrganiserStore.Entry> result=new ArrayList<>();Set<String> ids=new HashSet<>();
        for(int i=0;i<array.length();i++){JSONObject e=array.getJSONObject(i);Object done=e.get("done");if(!(done instanceof Boolean))throw new IOException("Invalid completion status");OrganiserStore.Entry entry=new OrganiserStore.Entry(string(e,"id"),OrganiserStore.Kind.valueOf(string(e,"kind")),string(e,"title"),string(e,"body"),string(e,"when"),string(e,"carrier"),(Boolean)done);OrganiserStore.validate(entry);if(!ids.add(entry.id))throw new IOException("Duplicate entry");result.add(entry);}
        return result;
    }
    private static String string(JSONObject o,String key)throws JSONException,IOException{Object v=o.get(key);if(!(v instanceof String))throw new IOException("Invalid "+key);return (String)v;}
}
