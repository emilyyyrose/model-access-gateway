
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class RedisClient {

    public static void main(String[] args) throws Exception {
        try (var socket = new Socket("127.0.0.1", 21379)) {
            socket.setSoTimeout(3000);
            
            // Construct the RESP command. 
            String key = "test:mykey";
            String command = "*2\r\n"
                    + "$4\r\n"
                    + "INCR\r\n"
                    + "$" + key.length() + "\r\n"
                    + key + "\r\n";

            // Convert to bytes for sending
            byte[] commandBytes = command.getBytes(StandardCharsets.US_ASCII);

            // Send it. Write the bytes to the output stream and flush.
            OutputStream output = socket.getOutputStream();
            output.write(commandBytes);
            output.flush();

            // Read the reply. Read one CRLF-terminated line. 
            InputStream input = socket.getInputStream();
            String reply = readLine(input);

            // Verify the first character is :. Parse everything after it as a long.
            if (reply.startsWith(":")) {
                long value = Long.parseLong(reply.substring(1).trim());
                System.out.println("Counter: " + value);
            } else {
                throw new IOException("Incorrect prefix: " + reply);
            }
        }
    }

    public static String readLine(InputStream input) throws IOException {
        var line = new ByteArrayOutputStream();
        while (line.size() <= 1024) {
            int next = input.read();
            if (next == -1) {
                throw new EOFException("Response ended inside a line");
            }
            if (next == '\r') {
                if (input.read() != '\n') {
                    throw new IOException("Line does not end with CRLF");
                }
                return line.toString(StandardCharsets.US_ASCII);
            }
            line.write(next);
        }
        throw new IOException("Response line is too long");
    }
}