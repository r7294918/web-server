import java.io.*;
import java.net.*;
import java.text.*;
import java.util.*;

//handle one client connection in a thread
public class ClientHandler implements Runnable {
    private Socket socket;
    private BufferedReader in;
    private OutputStream out;
    private String ip;
    private SimpleDateFormat gmtFormat;
    private String method;
    private boolean keepAlive;

    public ClientHandler(Socket s) {
        socket = s;
    }



    @Override
    public void run() {
        try {
            in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            out = socket.getOutputStream();
            ip = socket.getInetAddress().getHostAddress();

            //GMT time for HTTP header
            gmtFormat = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
            gmtFormat.setTimeZone(TimeZone.getTimeZone("GMT"));

            //persistent connection loop
            while (true) {
                socket.setSoTimeout(5000);

                //read request line
                String requestLine = in.readLine();
                if (requestLine == null || requestLine.isEmpty()) {
                    break;
                }

                //parse method and path
                String[] parts = requestLine.split(" ");
                if (parts.length < 2) {
                    sendErrorResponse(400);
                    if (!keepAlive) break;
                    else continue;
                }
                method = parts[0];
                if (!method.equals("GET") && !method.equals("HEAD")) {
                    sendErrorResponse(400);
                    if (!keepAlive) break;
                    else continue;
                }

                String path = parts[1].equals("/") ? "/index.html" : parts[1];
                File file = new File(WebServer.WEB_ROOT + path);

                //read headers
                Map<String, String> headers = new HashMap<>();
                String line;
                while ((line = in.readLine()) != null && !line.isEmpty()) {
                    int idx = line.indexOf(":");
                    if (idx > 0) {
                        String key = line.substring(0, idx).trim().toLowerCase();
                        String val = line.substring(idx + 1).trim();
                        headers.put(key, val);
                    }
                }

                //check keep-alive
                String connHeader = headers.get("connection");
                keepAlive = !"close".equalsIgnoreCase(connHeader);

                //set status code
                int code = 200;
                if (!file.exists()) code = 404;
                else if (!file.canRead()) code = 403;

                //check If-Modified-Since
                boolean modified = true;
                if (code == 200 && headers.containsKey("if-modified-since")) {
                    try {
                        long clientTime = gmtFormat.parse(headers.get("if-modified-since")).getTime();
                        long fileTime = file.lastModified();
                        if (fileTime <= clientTime) {
                            code = 304;
                            modified = false;
                        }
                    } catch (ParseException e) {}
                }

                //send response
                sendResponse(code, file, modified);


                log(code, path);
                if (!keepAlive) break;
            }
        } catch (SocketTimeoutException e) {
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            close();
        }
    }



    //send HTTP response
    private void sendResponse(int code, File file, boolean sendBody) throws IOException {
        PrintWriter pw = new PrintWriter(out);
        String status = switch (code) {
            case 200-> "200 OK";
            case 304-> "304 Not Modified";
            case 403-> "403 Forbidden";
            case 404-> "404 Not Found";
            default-> "400 Bad Request";
        };


        pw.println("HTTP/1.1 " + status);
        pw.println("Server: SimpleJavaServer");
        if (file != null && file.exists()) {
            pw.println("Last-Modified: " + gmtFormat.format(file.lastModified()));
        }
        pw.println("Connection: " + (keepAlive ? "keep-alive" : "close"));

        if (code == 200 && sendBody) {
            pw.println("Content-Length: " + file.length());
            pw.println("Content-Type: " + getMimeType(file.getName()));
            pw.println();
            pw.flush();

            //send file content
            try (FileInputStream fis = new FileInputStream(file)) {
                byte[] buffer = new byte[8192];
                int len;
                while ((len = fis.read(buffer)) != -1) {
                    out.write(buffer, 0, len);
                }
                out.flush();
            }
        } else if (code == 304) {
            pw.println();
            pw.flush();
        } else {
            String errorBody = "<html><body><h1>" + status + "</h1></body></html>";
            pw.println("Content-Length: " + errorBody.length());
            pw.println("Content-Type: text/html");
            pw.println();
            pw.flush();


            if (!method.equals("HEAD")) {
                out.write(errorBody.getBytes());
                out.flush();
            }
        }
    }


    //send error response
    private void sendErrorResponse(int code) throws IOException {
        PrintWriter pw = new PrintWriter(out);
        String status = (code == 400) ? "400 Bad Request" : "500 Internal Server Error";
        pw.println("HTTP/1.1 " + status);
        pw.println("Server: SimpleJavaServer");
        pw.println("Connection: close");
        pw.println("Content-Type: text/html");
        pw.println();

        String body = "<html><body><h1>" + status + "</h1></body></html>";
        pw.flush();
        keepAlive = false;
    }


    //get MIME type
    private String getMimeType(String fileName) {
        if (fileName.endsWith(".html")) return "text/html";
        if (fileName.endsWith(".txt"))  return "text/plain";
        if (fileName.endsWith(".jpg"))  return "image/jpeg";
        if (fileName.endsWith(".png"))  return "image/png";
        return "application/octet-stream";
    }


    //write log to file
    private void log(int code, String path) {
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
        try (FileWriter fw = new FileWriter("log.txt", true)) {
            fw.write(ip + " | " + time + " | " + path + " | " + code + "\n");
        } catch (IOException ignored) {}
    }



    private void close() {
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {}
    }
}