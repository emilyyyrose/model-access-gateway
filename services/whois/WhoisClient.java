
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class WhoisClient {

    public static void main(String[] args) throws Exception {
        try (var socket = new Socket("127.0.0.1", 21043)) {
            socket.setSoTimeout(3000);

            // Sending a Request
            OutputStream output = socket.getOutputStream();
            output.write("jacks-crabs\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            output.flush();

            // Reading until EOF.
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[1024];
            int bytesRead;

            InputStream input = socket.getInputStream();
            while ((bytesRead = input.read(chunk)) != -1) {
                buffer.write(chunk, 0, bytesRead);
                if (buffer.size() > 8192) {     // Safety cap
                    throw new IOException("WHOIS response too large");
                }
            }
            String response = buffer.toString(StandardCharsets.US_ASCII);

            // Extracting the tier. 
            if (response.startsWith("No such domain: ")) {
                System.out.println("Extracted tier: DEFAULT (unknown user)");
                return;
            }

            String[] lines = response.split("\n");
            for (String line : lines) {
                if (line.toLowerCase().startsWith("tier:")) {
                    // The value after the colon is the tier.
                    String tier = line.substring(line.indexOf(':') + 1).trim();
                    System.out.println("Raw response: " + response);
                    System.out.println("Extracted tier: " + tier);
                    return;
                }
            }
            throw new IOException("Tier not found in WHOIS response");

        }
    }
}
