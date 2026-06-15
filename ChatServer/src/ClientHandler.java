import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class ClientHandler implements Runnable {
    private final Socket socket;//一对一和客户端连接通道
    private final Server server;//服务器主类
    private BufferedReader reader;
    private BufferedWriter writer;
    private String nickname;
    private volatile boolean connected = true;
    private volatile boolean registered = false;

    public ClientHandler(Socket socket, Server server) {
        this.socket = socket;
        this.server = server;

        try {
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            server.log("初始化客户端流异常：" + e.getMessage());
            close();
        }
    }

    @Override
    public void run() {
        if (reader == null || writer == null) {
            close();
            return;
        }

        try {
            nickname = reader.readLine();

            if (nickname == null) {
                return;
            }

            nickname = nickname.trim();

            if (nickname.isEmpty()) {
                sendMessage("ERROR: 昵称不能为空");
                return;
            }

            if (!server.addClient(nickname, this)) {
                sendMessage("ERROR: 昵称无效或已存在");
                return;
            }

            registered = true;

            sendMessage("SUCCESS: 欢迎进入聊天室");
            server.broadcast("系统消息：" + nickname + " 进入了聊天室");

            String message;

            while (connected && (message = reader.readLine()) != null) {
                message = message.trim();

                if (message.equalsIgnoreCase("exit")) {
                    break;
                }

                if (!message.isEmpty()) {
                    server.broadcast(nickname + "：" + message);
                }
            }

        } catch (IOException e) {
            if (connected) {
                server.log("客户端 " + (nickname == null ? "未知用户" : nickname) + " 通信异常：" + e.getMessage());
            }
        } finally {
            close();

            if (registered && server.removeClient(nickname, this)) {
                server.broadcast("系统消息：" + nickname + " 已离开聊天室");
            }
        }
    }

    public synchronized void sendMessage(String message) {
        if (!connected || writer == null) {
            return;
        }

        try {
            writer.write(message);
            writer.newLine();
            writer.flush();
        } catch (IOException e) {
            connected = false;
        }
    }

    public boolean isConnected() {
        return connected && socket != null && !socket.isClosed();
    }

    public void close() {
        connected = false;

        try {
            if (writer != null) {
                writer.close();
            }
        } catch (IOException ignored) {
        }

        try {
            if (reader != null) {
                reader.close();
            }
        } catch (IOException ignored) {
        }

        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
    }
}