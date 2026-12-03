package in.tjm;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class Locations {
  private static final Map<String,List<String>> BY_STATE=load();

  private static Map<String,List<String>> load(){
    InputStream data=Locations.class.getResourceAsStream("/locations.tsv");
    if(data==null) throw new IllegalStateException("Missing locations.tsv resource");
    Map<String,List<String>> locations=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    try(BufferedReader reader=new BufferedReader(new InputStreamReader(data,StandardCharsets.UTF_8))){
      String line; int lineNumber=0;
      while((line=reader.readLine())!=null){
        lineNumber++;
        if(line.isBlank()||line.startsWith("#")) continue;
        String[] parts=line.split("\\t",2);
        if(parts.length!=2||parts[0].isBlank()) throw new IllegalStateException("Invalid locations.tsv entry at line "+lineNumber);
        List<String> districts=Arrays.stream(parts[1].split("\\|"))
          .map(String::trim).filter(d->!d.isEmpty()).distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList();
        if(districts.isEmpty()||locations.putIfAbsent(parts[0].trim(),districts)!=null)
          throw new IllegalStateException("Invalid locations.tsv entry at line "+lineNumber);
      }
    }catch(IOException e){ throw new ExceptionInInitializerError(e); }
    if(locations.isEmpty()) throw new IllegalStateException("No locations loaded from locations.tsv");
    return Collections.unmodifiableMap(locations);
  }

  public static Map<String,List<String>> all(){ return BY_STATE; }
  public static boolean contains(String state,String district){ return state!=null&&district!=null&&BY_STATE.containsKey(state)&&BY_STATE.get(state).contains(district); }
  private Locations(){}
}
