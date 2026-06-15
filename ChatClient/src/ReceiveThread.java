import java.io.BufferedReader;
import java.io.IOException;

public class ReceiveThread extends Thread {         //extends用于表示继承自java官方的THread类
    private final Client client;   //final表示最终的，变量被赋值后就不会再改变
    private final BufferedReader reader;//读取服务器发送的东西

    public ReceiveThread(Client client, BufferedReader reader) {
        this.client = client;
        this.reader = reader;
        setName("chat-client-receiver");//给线程起名字
    }

    @Override  //重写线程核心方法
    public void run() {
        try {
            String message;

            while (!Thread.currentThread().isInterrupted() && (message = reader.readLine()) != null) {
                client.appendMessage(message);  //调用客户端的方法，展示收到的消息
            }

            if (!Thread.currentThread().isInterrupted()) {
                client.handleConnectionError("服务器已关闭连接");
            }

        } catch (IOException e) {
            if (!Thread.currentThread().isInterrupted()) {
                client.handleConnectionError("与服务器的连接已断开：" + e.getMessage());
            }
        }
    }
}