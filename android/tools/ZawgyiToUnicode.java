import com.google.myanmartools.TransliterateZ2U;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Converts standard input from Zawgyi to Unicode, line by line. Used by import_ornagai.py. */
public class ZawgyiToUnicode {
    public static void main(String[] args) throws IOException {
        TransliterateZ2U converter = new TransliterateZ2U("Zawgyi to Unicode");
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        PrintStream out = new PrintStream(new BufferedOutputStream(System.out), false, "UTF-8");
        for (String line; (line = in.readLine()) != null; ) out.print(converter.convert(line) + "\n");
        out.flush();
    }
}
