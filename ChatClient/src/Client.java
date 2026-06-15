import javax.swing.*;
import javax.swing.border.Border;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

public class Client extends JFrame {    //继承自窗口类JFrame
    private JTextField ipField;      //第一类变量，界面组件 这个是服务器ip输入框
    private JTextField portField;    //端口输入框
    private JTextField nicknameField;//昵称输入框
    private JTextArea chatArea;//聊天记录展示框
    private JTextField inputField;//消息输入框
    private JButton connectBtn;//链接按钮
    private JButton sendBtn;//发送按钮
    private JButton disconnectBtn;//退出按钮

    private Socket socket;//套接字，客户端与服务器的连接通道
    private BufferedWriter writer;//写数据
    private BufferedReader reader;//读数据
    private ReceiveThread receiveThread;
    private volatile boolean isConnected = false;//volatile保证多线程下，isconnected状态实时同步

    private static final int CONNECT_TIMEOUT = 5000;//常量，连接超时时间
    private static final int HANDSHAKE_TIMEOUT = 5000;

    public Client() {
        initUI();
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);//不直接关闭窗口？？

        addWindowListener(new WindowAdapter() {//addWindowListener：给窗口添加一个“事件监听器”
            @Override  //WindowAdapter：一个适配器类，让你不需要实现所有窗口事件，只关心重写的方法
            public void windowClosing(WindowEvent e) {//e作为窗口事件变量可以拿来获取信息
                disconnect();
                System.exit(0);
            }
        });
    }

    private void initUI() {
        setTitle("全民聊天室");
        setSize(650, 500);//单位是像素
        setLocationRelativeTo(null);//设置窗口在屏幕中央显示
        setLayout(new BorderLayout(10, 10));//设置主布局为边框布局，组件之间的水平、垂直间距均为10像素
          //顶部面板，使用网格布局 2行一列，第一个行间距，第二个列间距
        JPanel topPanel = new JPanel(new GridLayout(2, 1, 5, 5));
        //创建空边框，border边框
        Border topBorder = BorderFactory.createEmptyBorder(10, 10, 0, 10);
        topPanel.setBorder(topBorder);
                            //FlowLayout.LEFT：流式布局,水平间距10，垂直间距5
        JPanel inputRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));
        inputRow.add(new JLabel("服务器IP："));//标签
        ipField = new JTextField("127.0.0.1", 10);//创建一个ip输入框
        inputRow.add(ipField);

        inputRow.add(new JLabel("端口："));
        portField = new JTextField("8888", 5);
        inputRow.add(portField);

        inputRow.add(new JLabel("昵称："));
        nicknameField = new JTextField(8);
        inputRow.add(nicknameField);

        topPanel.add(inputRow);
        //创建按钮行面板，流式布局左对齐
        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));
        connectBtn = new JButton("进入聊天室");
        connectBtn.setPreferredSize(new Dimension(120, 30));//首选按钮大小

        disconnectBtn = new JButton("退出聊天室");
        disconnectBtn.setPreferredSize(new Dimension(120, 30));
        disconnectBtn.setEnabled(false);//设置退出按钮一开始是禁用状态

        btnRow.add(connectBtn);
        btnRow.add(disconnectBtn);

        topPanel.add(btnRow);//将按钮行添加到顶部面板的第二行
        add(topPanel, BorderLayout.NORTH);
        //private JTextArea chatArea;//聊天记录展示框
        chatArea = new JTextArea();
        chatArea.setEditable(false);//不可修改
        chatArea.setLineWrap(true);//自动换行
        chatArea.setWrapStyleWord(true);//按单词边界换行
        chatArea.setFont(new Font("微软雅黑", Font.PLAIN, 14));//plain常规样式
        //创建滚动面板，超出时显示滚动条
        JScrollPane logScrollPane = new JScrollPane(chatArea);
        logScrollPane.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));

        add(logScrollPane, BorderLayout.CENTER);

        JPanel bottomPanel = new JPanel(new BorderLayout(10, 10));
        //创建空边框
        Border bottomBorder = BorderFactory.createEmptyBorder(0, 10, 10, 10);
        bottomPanel.setBorder(bottomBorder);

        inputField = new JTextField();
        inputField.setFont(new Font("微软雅黑", Font.PLAIN, 14));
        inputField.setEnabled(false);

        sendBtn = new JButton("发送");
        sendBtn.setPreferredSize(new Dimension(80, 30));
        sendBtn.setEnabled(false);

        bottomPanel.add(inputField, BorderLayout.CENTER);
        bottomPanel.add(sendBtn, BorderLayout.EAST);

        add(bottomPanel, BorderLayout.SOUTH);

        bindEvents();
    }

    private void bindEvents() {
        connectBtn.addActionListener(e -> connect());
        disconnectBtn.addActionListener(e -> disconnect());
        sendBtn.addActionListener(e -> sendMessage());
        inputField.addActionListener(e -> sendMessage());
    }

    private void connect() {//连接服务器最核心的网络逻辑
        String ip = ipField.getText().trim();
        String portStr = portField.getText().trim();
        String nickname = nicknameField.getText().trim();

        if (ip.isEmpty() || portStr.isEmpty() || nickname.isEmpty()) {
            JOptionPane.showMessageDialog(this, "服务器IP、端口和昵称不能为空！", "输入错误", JOptionPane.WARNING_MESSAGE);
            return;
        }

        if (nickname.equals("管理员")) {
            JOptionPane.showMessageDialog(this, "昵称不能为\"管理员\"！", "昵称错误", JOptionPane.WARNING_MESSAGE);
            return;
        }

        int port;

        try {
            port = Integer.parseInt(portStr);//尝试将端口号转换为整数，如果转换失败有以下操作
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "端口号必须是整数！", "端口错误", JOptionPane.WARNING_MESSAGE);
            return;
        }

        if (port < 1024 || port > 65535) {
            JOptionPane.showMessageDialog(this, "端口号必须在1024-65535之间！", "端口错误", JOptionPane.WARNING_MESSAGE);
            return;
        }

        connectBtn.setEnabled(false);
        appendMessage("系统消息：正在连接服务器...");

        new Thread(() -> {
            try {
                socket = new Socket();
                socket.connect(new InetSocketAddress(ip, port), CONNECT_TIMEOUT);
                socket.setSoTimeout(HANDSHAKE_TIMEOUT);//设置握手超时时间

                writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
                reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));

                writer.write(nickname);
                writer.newLine();//写入换行符，写到服务器里面，服务器也会按行读取
                writer.flush();//将缓冲区里面的字符全部上传

                String response = reader.readLine();

                if (response == null) {
                    throw new IOException("服务器未返回验证结果");
                }

                if (response.startsWith("SUCCESS")) {
                    socket.setSoTimeout(0);
                    isConnected = true;

                    receiveThread = new ReceiveThread(this, reader);
                    receiveThread.start();

                    SwingUtilities.invokeLater(() -> {
                        appendMessage("系统消息：成功连接到服务器");
                        setConnectedState(true);
                        inputField.requestFocusInWindow();
                    });

                } else if (response.startsWith("ERROR")) {
                    String errorMsg = response.length() > 7 ? response.substring(7).trim() : "连接失败";
                    throw new IOException(errorMsg);

                } else {
                    throw new IOException("服务器返回了未知握手消息：" + response);
                }

            } catch (SocketTimeoutException e) {
                showConnectError("连接超时，请检查服务器是否启动、IP地址和端口是否正确");
            } catch (IOException e) {
                showConnectError("连接失败：" + e.getMessage());
            }
        }, "chat-client-connect").start();
    }

    private void disconnect() {
        if (!isConnected) {
            cleanup();
            SwingUtilities.invokeLater(() -> setConnectedState(false));
            return;
        }

        try {
            if (writer != null) {
                writer.write("exit");//给服务器发送exit指令，退出
                writer.newLine();
                writer.flush();
            }
        } catch (IOException ignored) {
        }

        cleanup();
        appendMessage("系统消息：已断开与服务器的连接");

        SwingUtilities.invokeLater(() -> setConnectedState(false));
    }

    private void sendMessage() {
        String message = inputField.getText().trim();

        if (message.isEmpty() || !isConnected) {
            return;
        }

        try {
            writer.write(message);
            writer.newLine();
            writer.flush();
            inputField.setText("");

        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "发送消息失败，连接已断开", "网络错误", JOptionPane.ERROR_MESSAGE);
            disconnect();
        }
    }

    public void appendMessage(String message) {
        SwingUtilities.invokeLater(() -> {
            chatArea.append(message + "\n");
            chatArea.setCaretPosition(chatArea.getDocument().getLength());
        });
    }

    public void handleConnectionError(String message) {
        if (!isConnected) {
            return;
        }

        SwingUtilities.invokeLater(() -> {
            if (!isConnected) {
                return;
            }

            JOptionPane.showMessageDialog(this, message, "网络错误", JOptionPane.ERROR_MESSAGE);
            cleanup();
            setConnectedState(false);
            appendMessage("系统消息：与服务器的连接已断开");
        });
    }

    private void showConnectError(String message) {
        SwingUtilities.invokeLater(() -> {
            JOptionPane.showMessageDialog(this, message, "连接失败", JOptionPane.ERROR_MESSAGE);
            cleanup();
            setConnectedState(false);
        });
    }

    private void cleanup() {
        isConnected = false;

        if (receiveThread != null && receiveThread.isAlive()) {
            receiveThread.interrupt();
        }

        receiveThread = null;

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

        writer = null;
        reader = null;
        socket = null;
    }

    private void setConnectedState(boolean connected) {
        ipField.setEnabled(!connected);
        portField.setEnabled(!connected);
        nicknameField.setEnabled(!connected);
        connectBtn.setEnabled(!connected);
        disconnectBtn.setEnabled(connected);
        inputField.setEnabled(connected);
        sendBtn.setEnabled(connected);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Client().setVisible(true));
    }
}