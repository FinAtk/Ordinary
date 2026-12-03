import javax.tools.*;
import com.sun.source.util.JavacTask;
import java.util.*;
public class ParseJava {
    public static void main(String[] args)throws Exception {
        JavaCompiler c=ToolProvider.getSystemJavaCompiler();DiagnosticCollector<JavaFileObject> d=new DiagnosticCollector<>();
        try(StandardJavaFileManager fm=c.getStandardFileManager(d,null,null)){
            JavacTask t=(JavacTask)c.getTask(null,fm,d,List.of("-proc:none","--release","17"),null,fm.getJavaFileObjectsFromStrings(Arrays.asList(args)));t.parse();
            for(Diagnostic<?> x:d.getDiagnostics()){System.out.println(x);if(x.getKind()==Diagnostic.Kind.ERROR)System.exit(1);}
            System.out.println("Java syntax parsed: "+args.length+" files");
        }
    }
}
