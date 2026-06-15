import javax.swing.*;
import javax.swing.border.Border;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class Server extends JFrame {
    private JTextField portField;
    private JTextArea logArea;
    private JTextField kickField;
    private JButton startBtn;
    private JButton stopBtn;
    private JButton kickBtn;
    private DefaultListModel<String> userListModel;
    private JList<String> userList;
    private JTextField adminInputField;
    private JButton adminSendBtn;

    private ServerSocket serverSocket;
    private Thread acceptThread;
    private Thread monitorThread;
    private final Map<String, ClientHandler> clients = new ConcurrentHashMap<>();
    private volatile boolean isRunning = false;

    public Server() {
        initUI();
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                stopServer();
                System.exit(0);
            }
        });
    }

    private void initUI() {
        setTitle("聊天室服务器（管理员）");
        setSize(850, 550);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(10, 10));

        JPanel topPanel = new JPanel();
        topPanel.add(new JLabel("端口号："));
        portField = new JTextField("8888", 6);
        startBtn = new JButton("启动服务");
        stopBtn = new JButton("停止服务");
        stopBtn.setEnabled(false);

        topPanel.add(portField);
        topPanel.add(startBtn);
        topPanel.add(stopBtn);
        add(topPanel, BorderLayout.NORTH);

        JPanel centerPanel = new JPanel(new BorderLayout(10, 10));
        Border centerBorder = BorderFactory.createEmptyBorder(0, 10, 0, 10);
        centerPanel.setBorder(centerBorder);

        logArea = new JTextArea();
        logArea.setEditable(false);
        logArea.setLineWrap(true);
        logArea.setWrapStyleWord(true);
        logArea.setFont(new Font("微软雅黑", Font.PLAIN, 14));

        JScrollPane logScrollPane = new JScrollPane(logArea);
        centerPanel.add(logScrollPane, BorderLayout.CENTER);

        userListModel = new DefaultListModel<>();
        userList = new JList<>(userListModel);
        userList.setFont(new Font("微软雅黑", Font.PLAIN, 14));
        userList.setBorder(BorderFactory.createTitledBorder("在线聊客"));

        JScrollPane userScrollPane = new JScrollPane(userList);
        userScrollPane.setPreferredSize(new Dimension(200, 0));
        centerPanel.add(userScrollPane, BorderLayout.EAST);

        add(centerPanel, BorderLayout.CENTER);

        JPanel bottomPanel = new JPanel(new BorderLayout(10, 10));
        Border bottomBorder = BorderFactory.createEmptyBorder(0, 10, 10, 10);
        bottomPanel.setBorder(bottomBorder);

        JPanel kickPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));
        kickPanel.add(new JLabel("踢出聊客："));
        kickField = new JTextField(12);
        kickBtn = new JButton("踢出");
        kickBtn.setEnabled(false);

        kickPanel.add(kickField);
        kickPanel.add(kickBtn);
        bottomPanel.add(kickPanel, BorderLayout.WEST);

        JPanel adminPanel = new JPanel(new BorderLayout(10, 5));
        adminInputField = new JTextField();
        adminInputField.setFont(new Font("微软雅黑", Font.PLAIN, 14));
        adminInputField.setEnabled(false);

        adminSendBtn = new JButton("发送");
        adminSendBtn.setPreferredSize(new Dimension(80, 30));
        adminSendBtn.setEnabled(false);

        adminPanel.add(adminInputField, BorderLayout.CENTER);
        adminPanel.add(adminSendBtn, BorderLayout.EAST);
        bottomPanel.add(adminPanel, BorderLayout.CENTER);

        add(bottomPanel, BorderLayout.SOUTH);

        bindEvents();
    }

    private void bindEvents() {
        startBtn.addActionListener(e -> startServer());
        stopBtn.addActionListener(e -> stopServer());
        kickBtn.addActionListener(e -> kickClient());
        adminSendBtn.addActionListener(e -> sendAdminMessage());
        adminInputField.addActionListener(e -> sendAdminMessage());
    }

    private void startServer() {
        String portStr = portField.getText().trim();

        if (portStr.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请输入端口号！", "输入错误", JOptionPane.WARNING_MESSAGE);
            return;
        }

        int port;

        try {
            port = Integer.parseInt(portStr);
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "端口号必须是整数！", "端口错误", JOptionPane.WARNING_MESSAGE);
            return;
        }

        if (port < 1024 || port > 65535) {
            JOptionPane.showMessageDialog(this, "端口号必须在1024-65535之间！", "端口错误", JOptionPane.WARNING_MESSAGE);
            return;
        }

        try {
            serverSocket = new ServerSocket(port);
            isRunning = true;

            log("=====================================");
            log("服务器已启动，监听端口：" + port);
            log("=====================================");

            setServerRunningState(true);

            acceptThread = new Thread(this::acceptConnections, "chat-server-accept");
            acceptThread.start();

            monitorThread = new Thread(this::monitorClients, "chat-server-monitor");
            monitorThread.start();

        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "端口被占用或无法启动服务器：" + e.getMessage(), "启动失败", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void acceptConnections() {
        while (isRunning) {
            try {
                Socket socket = serverSocket.accept();
                log("新客户端连接：" + socket.getInetAddress().getHostAddress());

                ClientHandler handler = new ClientHandler(socket, this);
                new Thread(handler, "chat-client-handler").start();

            } catch (IOException e) {
                if (isRunning) {
                    log("接受连接异常：" + e.getMessage());
                }
            }
        }
    }

    private void monitorClients() {
        while (isRunning) {
            try {
                Thread.sleep(1000);

                clients.forEach((nickname, handler) -> {
                    if (!handler.isConnected() && removeClient(nickname, handler)) {
                        broadcast("系统消息：" + nickname + " 已离开聊天室");
                    }
                });

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private void stopServer() {
        if (!isRunning) {
            return;
        }

        isRunning = false;
        broadcast("系统消息：服务器即将关闭，请各位用户下线");

        clients.values().forEach(ClientHandler::close);
        clients.clear();

        SwingUtilities.invokeLater(() -> userListModel.clear());

        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException e) {
            log("关闭服务器异常：" + e.getMessage());
        }

        if (acceptThread != null) {
            acceptThread.interrupt();
        }

        if (monitorThread != null) {
            monitorThread.interrupt();
        }

        setServerRunningState(false);

        log("=====================================");
        log("服务器已停止");
        log("=====================================");
    }

    private void kickClient() {
        String nickname = kickField.getText().trim();

        if (nickname.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请输入要踢出的聊客昵称！", "输入错误", JOptionPane.WARNING_MESSAGE);
            return;
        }

        ClientHandler handler = clients.get(nickname);

        if (handler == null) {
            JOptionPane.showMessageDialog(this, "该聊客不存在！", "操作失败", JOptionPane.WARNING_MESSAGE);
            return;
        }

        if (removeClient(nickname, handler)) {
            handler.sendMessage("系统消息：你已被管理员踢出聊天室");
            handler.close();

            broadcast("系统消息：" + nickname + " 已被管理员踢出聊天室");
            log("管理员踢出了用户：" + nickname);
            kickField.setText("");
        }
    }

    private void sendAdminMessage() {
        String message = adminInputField.getText().trim();

        if (message.isEmpty()) {
            JOptionPane.showMessageDialog(this, "消息不能为空！", "输入错误", JOptionPane.WARNING_MESSAGE);
            return;
        }

        broadcast("管理员：" + message);
        adminInputField.setText("");
    }

    public void broadcast(String message) {
        log(message);

        clients.values().forEach(handler -> handler.sendMessage(message));
    }

    public boolean addClient(String nickname, ClientHandler handler) {
        if (nickname == null || nickname.trim().isEmpty() || nickname.equals("管理员")) {
            return false;
        }

        ClientHandler oldHandler = clients.putIfAbsent(nickname, handler);

        if (oldHandler != null) {
            return false;
        }

        SwingUtilities.invokeLater(() -> {
            if (!userListModel.contains(nickname)) {
                userListModel.addElement(nickname);
            }
        });

        return true;
    }

    public boolean removeClient(String nickname, ClientHandler handler) {
        if (nickname == null || handler == null) {
            return false;
        }

        boolean removed = clients.remove(nickname, handler);

        if (removed) {
            SwingUtilities.invokeLater(() -> userListModel.removeElement(nickname));
        }

        return removed;
    }

    public void log(String message) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(message + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    private void setServerRunningState(boolean running) {
        portField.setEnabled(!running);
        startBtn.setEnabled(!running);
        stopBtn.setEnabled(running);
        kickBtn.setEnabled(running);
        adminInputField.setEnabled(running);
        adminSendBtn.setEnabled(running);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Server().setVisible(true));
    }
}
