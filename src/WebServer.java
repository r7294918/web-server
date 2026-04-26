import java.io.*;
import java.net.*;
import java.util.*;

public class WebServer {
    private static final int PORT = 8080;
    public static final String WEB_ROOT = "./webroot";

    public static void main(String[] args) throws IOException {
        ServerSocket serverSocket = new ServerSocket(PORT);
        System.out.println("Server started on port " + PORT);


        new File(WEB_ROOT).mkdirs();

        //accept clients and create threads
        while (true) {
            Socket socket = serverSocket.accept();
            new Thread(new ClientHandler(socket)).start();
        }
    }


}