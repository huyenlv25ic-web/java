package CK2;

import com.formdev.flatlaf.FlatIntelliJLaf;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import java.sql.*;
import java.util.Random;
import java.io.ByteArrayInputStream;
import javax.sound.sampled.*;

public class Minesweeper extends JFrame {
    // ==========================================
    // CẤU HÌNH KẾT NỐI SQL SERVER
    // ==========================================
    private static final String DB_URL = "jdbc:sqlserver://localhost:1433;databaseName=MinesweeperDB;encrypt=true;trustServerCertificate=true;";
    private static final String DB_USER = "sa";       
    private static final String DB_PASS = "Levanhuyen2021@";   
    private boolean isHeatmapOn = false;
    private Timer aiTimer;
    private int SIZE = 10;
    private int MINES = 15;
    private JButton[][] buttons;
    private int[][] board;
    private boolean firstClick = true;
    private boolean gameOver = false;
    private int cellsToOpen;
    private int flagsPlaced = 0;
    private int currentMode = 1;

    private final int[][] DIFF_SETTINGS = {{8, 10}, {10, 15}, {16, 40}, {20, 80}};
    private final String[] DIFF_NAMES = {"Dễ (8x8)", "Vừa (10x10)", "Khó (16x16)", "Siêu khó (20x20)"};

    private PlayerStats myStats;

    // UI Components
    private JLabel timeLabel, mineLabel;
    private JLabel pvpWinLabel; // Nhãn hiển thị số trận thắng PVP
    private JButton smileButton;
    private Timer timer;
    private int timeElapsed = 0;
    
    // UI PVP
    private JTextArea chatArea;
    private JTextField chatInput;
    private boolean isPVPMode = false;
    private boolean isHost = false;
    private JLabel myStatusLabel;
    private JLabel opponentStatusLabel;

    // Mạng PVP
    private ServerSocket serverSocket;
    private Socket socket;
    private PrintWriter out;
    private BufferedReader in;
    

    // Định nghĩa bảng màu Flat hiện đại
    private final Color[] NUM_COLORS = {
        new Color(41, 128, 185),   // 1
        new Color(39, 174, 96),    // 2
        new Color(192, 57, 43),    // 3
        new Color(142, 68, 173),   // 4
        new Color(211, 84, 0),     // 5
        new Color(22, 160, 133),   // 6
        new Color(44, 62, 80),     // 7
        new Color(127, 140, 141)   // 8
    };

    private final Font EMOJI_FONT_LARGE = new Font("Segoe UI Emoji", Font.PLAIN, 28);
    private final Font EMOJI_FONT_SMALL = new Font("Segoe UI Emoji", Font.PLAIN, 18);
    private final Font MAIN_UI_FONT = new Font("Segoe UI", Font.BOLD, 16);

    public Minesweeper() {
        try {
            UIManager.setLookAndFeel(new FlatIntelliJLaf());
            UIManager.put("Button.arc", 12); 
            UIManager.put("Component.arc", 12);
            UIManager.put("TextComponent.arc", 12);
            UIManager.put("ScrollBar.thumbArc", 999);
            UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        } catch (Exception ex) {
            System.err.println("Không thể khởi tạo giao diện FlatLaf");
        }
        
        loginAndLoadDB();
        
        setTitle("Minesweeper Premium - Người chơi: " + myStats.name);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                saveCurrentGame();
                System.exit(0);
            }
        });
        
        createMenuBar();
        startSinglePlayer(10, 15, 1);
        checkAndLoadSavedGame();
        setVisible(true);
    }
    private void startCustomMode() {
        JPanel panel = new JPanel(new GridLayout(2, 2, 5, 5));
        JTextField sizeInput = new JTextField("15");
        JTextField mineInput = new JTextField("30");
        panel.add(new JLabel("Kích thước cạnh (5 - 30):")); panel.add(sizeInput);
        panel.add(new JLabel("Số lượng mìn:")); panel.add(mineInput);

        int result = JOptionPane.showConfirmDialog(this, panel, "Cấu hình tùy chỉnh", JOptionPane.OK_CANCEL_OPTION);
        if (result == JOptionPane.OK_OPTION) {
            try {
                int s = Integer.parseInt(sizeInput.getText().trim());
                int m = Integer.parseInt(mineInput.getText().trim());
                if (s < 5 || s > 30 || m >= s * s || m < 1) {
                    JOptionPane.showMessageDialog(this, "Thông số không hợp lệ!", "Lỗi", JOptionPane.ERROR_MESSAGE);
                    return;
                }
                startSinglePlayer(s, m, 4); // Chế độ 4 đại diện cho Custom Mode
            } catch (NumberFormatException e) {
                JOptionPane.showMessageDialog(this, "Vui lòng nhập số nguyên!", "Lỗi", JOptionPane.ERROR_MESSAGE);
            }
        }
    }
    private void loginAndLoadDB() {
        while (true) {
            String name = JOptionPane.showInputDialog(null, "Nhập Tên Đăng Nhập:", "Hệ thống Tài Khoản", JOptionPane.QUESTION_MESSAGE);
            if (name == null) System.exit(0);
            name = name.trim();
            
            if (!name.isEmpty()) {
                try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                    String selectSQL = "SELECT * FROM PlayerStats WHERE Username = ?";
                    PreparedStatement pstmt = conn.prepareStatement(selectSQL);
                    pstmt.setString(1, name);
                    ResultSet rs = pstmt.executeQuery();

                    if (rs.next()) {
                        myStats = new PlayerStats(name);
                        myStats.wins[0] = rs.getInt("WinsEasy");
                        myStats.wins[1] = rs.getInt("WinsMedium");
                        myStats.wins[2] = rs.getInt("WinsHard");
                        myStats.wins[3] = rs.getInt("WinsExtreme");
                        myStats.wins[4] = rs.getInt("WinsPVP");
                        myStats.curStreak = rs.getInt("CurrentStreak");
                        myStats.maxStreak = rs.getInt("MaxStreak");
                        myStats.fastest[0] = rs.getInt("FastEasy");
                        myStats.fastest[1] = rs.getInt("FastMedium");
                        myStats.fastest[2] = rs.getInt("FastHard");
                        myStats.fastest[3] = rs.getInt("FastExtreme");
                        myStats.achievements[0] = rs.getInt("AchieveSpeed");
                        myStats.achievements[1] = rs.getInt("AchieveLucky");
                        myStats.achievements[2] = rs.getInt("AchieveExpert");
                        myStats.achievements[3] = rs.getInt("AchieveStreak");
                    } else {
                        String insertSQL = "INSERT INTO PlayerStats (Username) VALUES (?)";
                        PreparedStatement insertStmt = conn.prepareStatement(insertSQL);
                        insertStmt.setString(1, name);
                        insertStmt.executeUpdate();
                        myStats = new PlayerStats(name);
                    }
                    break;
                } catch (SQLException e) {
                    e.printStackTrace();
                    JOptionPane.showMessageDialog(null, "Lỗi kết nối CSDL!\n" + e.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                    System.exit(0);
                }
            }
        }
    }
    private void updateBoardTheme() {
        if (buttons == null) return;
        
        for (int i = 0; i < SIZE; i++) {
            for (int j = 0; j < SIZE; j++) {
                if (buttons[i][j] != null) {
                    // Kiểm tra xem ô này đã được mở hay chưa dựa vào Property đã đặt lúc mở
                    Object isOpened = buttons[i][j].getClientProperty("isOpened");
                    if (isOpened != null && (boolean) isOpened) {
                        // Nếu ô ĐÃ MỞ: Cập nhật lại màu nền và viền theo Theme mới vừa đổi
                        buttons[i][j].setBackground(UIManager.getColor("Panel.background"));
                        buttons[i][j].setBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")));
                    } else {
                        // Nếu ô CHƯA MỚ: Ép nút cập nhật lại màu mặc định của Button trong Theme mới
                        buttons[i][j].setBackground(UIManager.getColor("Button.background"));
                    }
                }
            }
        }
        // Vẽ lại giao diện bàn cờ
        getContentPane().repaint();
    }
    private void checkAchievements() {
        StringBuilder newAchieve = new StringBuilder();
        int totalWins = myStats.wins[0] + myStats.wins[1] + myStats.wins[2] + myStats.wins[3];

        // 1. Speed Runner (Thắng dưới 30 giây)
        if (myStats.achievements[0] == 0 && timeElapsed < 30) {
            myStats.achievements[0] = 1;
            newAchieve.append("⚡ Speed Runner (Thắng trận dưới 30s)\n");
        }
        // 2. Lucky Guy (Thắng mà không cắm bất kì một cây cờ nào)
        if (myStats.achievements[1] == 0 && flagsPlaced == 0) {
            myStats.achievements[1] = 1;
            newAchieve.append("🍀 Lucky Guy (Phá mìn không cần cắm cờ)\n");
        }
        // 3. Bom Expert (Tổng số trận thắng chơi đơn đạt từ 100 trở lên)
        if (myStats.achievements[2] == 0 && totalWins >= 100) {
            myStats.achievements[2] = 1;
            newAchieve.append("💣 Bom Expert (Tổng thắng đạt 100 trận)\n");
        }
        // 4. Win Streak x10 (Chuỗi thắng liên tiếp đạt từ 10 trận trở lên)
        if (myStats.achievements[3] == 0 && myStats.curStreak >= 10) {
            myStats.achievements[3] = 1;
            newAchieve.append("🔥 Win Streak x10 (Chuỗi thắng 10 trận liên tiếp)\n");
        }

        if (newAchieve.length() > 0) {
            JOptionPane.showMessageDialog(this, "🏆 BẠN ĐÃ MỞ KHÓA THÀNH TỰU MỚI:\n\n" + newAchieve.toString(), "Thành Tựu!", JOptionPane.INFORMATION_MESSAGE);
        }
    }
    private void saveHistoryToDB() {
    	String updateSQL = "UPDATE PlayerStats SET WinsEasy=?, WinsMedium=?, WinsHard=?, WinsExtreme=?, WinsPVP=?, " +
                "CurrentStreak=?, MaxStreak=?, FastEasy=?, FastMedium=?, FastHard=?, FastExtreme=?, " +
                "AchieveSpeed=?, AchieveLucky=?, AchieveExpert=?, AchieveStreak=? WHERE Username=?";
        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
             PreparedStatement pstmt = conn.prepareStatement(updateSQL)) {
            for(int i=0; i<5; i++) pstmt.setInt(i+1, myStats.wins[i]);
            pstmt.setInt(6, myStats.curStreak);
            pstmt.setInt(7, myStats.maxStreak);
            for(int i=0; i<4; i++) pstmt.setInt(i+8, myStats.fastest[i]);
            pstmt.setString(12, myStats.name);
            pstmt.setInt(12, myStats.achievements[0]);
            pstmt.setInt(13, myStats.achievements[1]);
            pstmt.setInt(14, myStats.achievements[2]);
            pstmt.setInt(15, myStats.achievements[3]);
            pstmt.setString(16, myStats.name); // Tăng index của name lên 16
            pstmt.executeUpdate();
        } catch (SQLException e) {
            System.out.println("Lỗi lưu dữ liệu: " + e.getMessage());
        }
    }

    private void showLeaderboard() {
        // ... (Giữ nguyên logic showLeaderboard)
        StringBuilder sb = new StringBuilder("🌍 BẢNG XẾP HẠNG TOÀN CẦU 🌍\n\n");
        sb.append("👑 TOP 3 CHUỖI THẮNG DÀI NHẤT:\n");
        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
            Statement stmt = conn.createStatement();
            ResultSet rsStreak = stmt.executeQuery("SELECT TOP 3 Username, MaxStreak FROM PlayerStats ORDER BY MaxStreak DESC");
            int rank = 1;
            while (rsStreak.next()) {
                sb.append(String.format(" %d. %s - %d trận\n", rank++, rsStreak.getString("Username"), rsStreak.getInt("MaxStreak")));
            }
            sb.append("\n⚡ KỶ LỤC TỐC ĐỘ:\n");
            String[] cols = {"FastEasy", "FastMedium", "FastHard", "FastExtreme"};
            String[] names = {"Mức Dễ", "Mức Vừa", "Mức Khó", "Mức Siêu Khó"};
            for (int i = 0; i < 4; i++) {
                String sql = "SELECT TOP 1 Username, " + cols[i] + " FROM PlayerStats WHERE " + cols[i] + " < 9999 ORDER BY " + cols[i] + " ASC";
                ResultSet rsFast = stmt.executeQuery(sql);
                if (rsFast.next()) {
                    sb.append("- ").append(names[i]).append(": ").append(rsFast.getString("Username")).append(" (").append(rsFast.getInt(cols[i])).append(" s)\n");
                } else {
                    sb.append("- ").append(names[i]).append(": Chưa có ai\n");
                }
            }
            JOptionPane.showMessageDialog(this, sb.toString(), "Leaderboard", JOptionPane.INFORMATION_MESSAGE);
        } catch (SQLException e) {}
    }

    private void showMyStats() {
        String info = String.format("👤 Người chơi: %s\n\n🏆 TỔNG SỐ TRẬN THẮNG:\n- Dễ: %d\n- Vừa: %d\n- Khó: %d\n- Siêu Khó: %d\n- PVP: %d\n\n🔥 CHUỖI THẮNG:\n- Hiện tại: %d\n- Kỷ lục: %d",
            myStats.name, myStats.wins[0], myStats.wins[1], myStats.wins[2], myStats.wins[3], myStats.wins[4],
            myStats.curStreak, myStats.maxStreak
        );
        JOptionPane.showMessageDialog(this, info, "Hồ Sơ Của Bạn", JOptionPane.INFORMATION_MESSAGE);
    }
    private void provideHint() {
        if (gameOver || firstClick) return;

        for (int i = 0; i < SIZE; i++) {
            for (int j = 0; j < SIZE; j++) {
                // Chỉ xét các ô số đã mở
                if (Boolean.TRUE.equals(buttons[i][j].getClientProperty("isOpened")) && board[i][j] > 0) {
                    int flags = 0, unopened = 0;
                    
                    // Vòng lặp đếm trạng thái các ô xung quanh
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dy = -1; dy <= 1; dy++) {
                            int nx = i + dx, ny = j + dy;
                            if (nx >= 0 && nx < SIZE && ny >= 0 && ny < SIZE) {
                                if (buttons[nx][ny].getText().equals("🚩")) flags++;
                                else if (!Boolean.TRUE.equals(buttons[nx][ny].getClientProperty("isOpened"))) unopened++;
                            }
                        }
                    }

                    // Kịch bản 1: Tìm thấy ô CHẮC CHẮN AN TOÀN
                    if (flags == board[i][j] && unopened > 0) {
                        for (int dx = -1; dx <= 1; dx++) {
                            for (int dy = -1; dy <= 1; dy++) {
                                int nx = i + dx, ny = j + dy;
                                if (nx >= 0 && nx < SIZE && ny >= 0 && ny < SIZE) {
                                    JButton btn = buttons[nx][ny];
                                    if (!Boolean.TRUE.equals(btn.getClientProperty("isOpened")) && !btn.getText().equals("🚩")) {
                                        btn.setBackground(new Color(129, 236, 236)); // Đổi màu xanh neon chỉ điểm
                                        JOptionPane.showMessageDialog(this, "💡 Gợi ý: Ô màu XANH LAM chắc chắn AN TOÀN!");
                                        return;
                                    }
                                }
                            }
                        }
                    }

                    // Kịch bản 2: Tìm thấy ô CHẮC CHẮN LÀ MÌN
                    if (flags + unopened == board[i][j] && unopened > 0) {
                        for (int dx = -1; dx <= 1; dx++) {
                            for (int dy = -1; dy <= 1; dy++) {
                                int nx = i + dx, ny = j + dy;
                                if (nx >= 0 && nx < SIZE && ny >= 0 && ny < SIZE) {
                                    JButton btn = buttons[nx][ny];
                                    if (!Boolean.TRUE.equals(btn.getClientProperty("isOpened")) && !btn.getText().equals("🚩")) {
                                        btn.setBackground(new Color(255, 118, 117)); // Đổi màu đỏ neon chỉ điểm
                                        JOptionPane.showMessageDialog(this, "💡 Gợi ý: Ô màu ĐỎ chắc chắn là MÌN!");
                                        return;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        JOptionPane.showMessageDialog(this, "🔮 Hiện tại thế trận chưa có điểm logic hiển nhiên. Hãy tự đoán một ô!");
    }
    private void createMenuBar() {
        JMenuBar menuBar = new JMenuBar();
        
        JMenu singleMenu = new JMenu("🎯 Chơi Đơn");
	     // 1. Vòng lặp này CHỈ thêm các mức độ khó mặc định vào trước
	     for (int i = 0; i < DIFF_NAMES.length; i++) {
	         int finalI = i;
	         JMenuItem item = new JMenuItem(DIFF_NAMES[i]);
	         item.addActionListener(e -> startSinglePlayer(DIFF_SETTINGS[finalI][0], DIFF_SETTINGS[finalI][1], finalI));
	         singleMenu.add(item);
	     }
	
	     // 2. Sau khi chạy hết vòng lặp, mới thêm duy nhất 1 nút Tùy chỉnh ở dưới cùng
	     singleMenu.add(new JSeparator()); // Vạch ngăn cách
	     JMenuItem customItem = new JMenuItem("⚙️ Tùy chỉnh...");
	     customItem.addActionListener(e -> startCustomMode());
	     singleMenu.add(customItem);

        JMenu pvpMenu = new JMenu("⚔️ Chơi PVP");
        JMenuItem hostItem = new JMenuItem("🏠 Tạo phòng");
        hostItem.addActionListener(e -> startPVPHost());
        JMenuItem joinItem = new JMenuItem("🔑 Vào phòng");
        joinItem.addActionListener(e -> joinPVP());
        pvpMenu.add(hostItem);
        pvpMenu.add(joinItem);

        JMenu statsMenu = new JMenu("📊 Thống kê");
        JMenuItem viewMyStats = new JMenuItem("👤 Hồ sơ cá nhân");
        viewMyStats.addActionListener(e -> showMyStats());
        JMenuItem viewGlobal = new JMenuItem("🏆 Bảng xếp hạng");
        viewGlobal.addActionListener(e -> showLeaderboard());
        statsMenu.add(viewMyStats);
        statsMenu.add(viewGlobal);
        
        JMenu themeMenu = new JMenu("🎨 Giao diện");
        JMenuItem lightMode = new JMenuItem("☀️ Light Mode");
        lightMode.addActionListener(e -> changeTheme(new FlatIntelliJLaf()));

        JMenuItem darkMode = new JMenuItem("🌙 Dark Mode");
        darkMode.addActionListener(e -> changeTheme(new com.formdev.flatlaf.FlatDarkLaf()));

        themeMenu.add(lightMode);
        themeMenu.add(darkMode);

        menuBar.add(singleMenu);
        menuBar.add(pvpMenu);
        menuBar.add(statsMenu);
        menuBar.add(themeMenu);
        setJMenuBar(menuBar);
    }
    private void changeTheme(LookAndFeel laf) {
        try {
            UIManager.setLookAndFeel(laf);
            // Cập nhật lại toàn bộ UI ngay lập tức
            SwingUtilities.updateComponentTreeUI(this);
            updateBoardTheme();
        } catch (Exception ex) {
            System.err.println("Lỗi đổi giao diện: " + ex.getMessage());
        }
    }
    private void startSinglePlayer(int size, int mines, int mode) {
        closeNetwork();
        this.SIZE = size; this.MINES = mines; this.currentMode = mode; this.isPVPMode = false;
        buildUI(); initGameParams();
    }

    private void startPVPHost() {
        closeNetwork();
        int choice = JOptionPane.showOptionDialog(this, "Chọn độ khó cho PVP:", "Tạo phòng",
                JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, DIFF_NAMES, DIFF_NAMES[1]);
        if (choice == -1) return;
        
        this.SIZE = DIFF_SETTINGS[choice][0]; this.MINES = DIFF_SETTINGS[choice][1];
        this.currentMode = choice; this.isPVPMode = true; this.isHost = true;
        
        buildUI(); initGameParams();
        
        new Thread(() -> {
            try {
                appendChat("[Hệ thống]: Đang mở phòng chờ kết nối tại cổng 12345...");
                serverSocket = new ServerSocket(12345);
                socket = serverSocket.accept();
                setupNetworkStreams();
                appendChat("[Hệ thống]: Đối thủ đã vào phòng! Trận đấu bắt đầu.");
                
                long seed = System.currentTimeMillis();
                sendNetworkMessage("INIT:" + SIZE + "," + MINES + "," + currentMode);
                sendNetworkMessage("SEED:" + seed);
                SwingUtilities.invokeLater(() -> generateBoardForPVP(seed));
            } catch (Exception ex) {}
        }).start();
    }

    private void joinPVP() {
        String ip = JOptionPane.showInputDialog(this, "Nhập địa chỉ IP Host:", "localhost");
        if (ip == null || ip.trim().isEmpty()) return;
        
        closeNetwork();
        this.isPVPMode = true; this.isHost = false; this.SIZE = 10; 
        buildUI();
        
        new Thread(() -> {
            try {
                appendChat("[Hệ thống]: Đang kết nối tới Host...");
                socket = new Socket(ip, 12345);
                setupNetworkStreams();
                appendChat("[Hệ thống]: Kết nối thành công! Đang chờ đối thủ tạo màn...");
            } catch (Exception ex) { appendChat("❌ Lỗi kết nối thất bại!"); }
        }).start();
    }
    private void executeChord(int x, int y) {
        if (board[x][y] <= 0) return;
        
        // 1. Đếm số cờ xung quanh ô hiện tại
        int flagCount = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                int nx = x + dx, ny = y + dy;
                if (nx >= 0 && nx < SIZE && ny >= 0 && ny < SIZE) {
                    if (buttons[nx][ny].getText().equals("🚩")) flagCount++;
                }
            }
        }
        
        // 2. Nếu số cờ bằng số trên ô, tự động mở các ô còn lại xung quanh
        if (flagCount == board[x][y]) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx >= 0 && nx < SIZE && ny >= 0 && ny < SIZE) {
                        JButton target = buttons[nx][ny];
                        if (!Boolean.TRUE.equals(target.getClientProperty("isOpened")) && !target.getText().equals("🚩")) {
                            reveal(nx, ny);
                        }
                    }
                }
            }
        }
    }
    private void saveCurrentGame() {
        if (gameOver || firstClick || isPVPMode) return; // Không lưu nếu game đã kết thúc hoặc đang PVP
        try (BufferedWriter bw = new BufferedWriter(new FileWriter("autosave.dat"))) {
            bw.write(SIZE + "," + MINES + "," + currentMode + "," + timeElapsed + "," + cellsToOpen + "," + flagsPlaced);
            bw.newLine();
            // Lưu ma trận bom
            for (int i = 0; i < SIZE; i++) {
                for (int j = 0; j < SIZE; j++) {
                    bw.write(board[i][j] + (j == SIZE - 1 ? "" : " "));
                }
                bw.newLine();
            }
            // Lưu trạng thái ẩn/hiện (1: Đã mở, 0: Chưa mở, 2: Đang cắm cờ)
            for (int i = 0; i < SIZE; i++) {
                for (int j = 0; j < SIZE; j++) {
                    int state = 0;
                    if (Boolean.TRUE.equals(buttons[i][j].getClientProperty("isOpened"))) state = 1;
                    else if (buttons[i][j].getText().equals("🚩")) state = 2;
                    bw.write(state + (j == SIZE - 1 ? "" : " "));
                }
                bw.newLine();
            }
        } catch (IOException e) { System.out.println("Lỗi tự động lưu: " + e.getMessage()); }
    }

    private void checkAndLoadSavedGame() {
        File file = new File("autosave.dat");
        if (!file.exists()) return;
        
        int choice = JOptionPane.showConfirmDialog(this, "Bạn có muốn tiếp tục ván đấu chưa hoàn thành trước đó không?", "Tiếp tục chơi", JOptionPane.YES_NO_OPTION);
        if (choice != JOptionPane.YES_OPTION) {
            file.delete(); return;
        }
        
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            String[] info = br.readLine().split(",");
            this.SIZE = Integer.parseInt(info[0]);
            this.MINES = Integer.parseInt(info[1]);
            this.currentMode = Integer.parseInt(info[2]);
            this.timeElapsed = Integer.parseInt(info[3]);
            this.cellsToOpen = Integer.parseInt(info[4]);
            this.flagsPlaced = Integer.parseInt(info[5]);
            
            // 🔥 SỬA TẠI ĐÂY: Phải cấp phát lại mảng board theo kích thước mới đọc từ file
            this.board = new int[SIZE][SIZE]; 
            
            buildUI(); // Vẽ lại giao diện theo kích thước cũ
            this.firstClick = false; this.gameOver = false;
            
            // Đọc ma trận board (Bây giờ sẽ không còn bị crash nữa)
            for (int i = 0; i < SIZE; i++) {
                String[] row = br.readLine().split(" ");
                for (int j = 0; j < SIZE; j++) board[i][j] = Integer.parseInt(row[j]);
            }
            
            
            // Phục hồi trạng thái các nút bấm
            Font cellEmojiFont = new Font("Segoe UI Emoji", Font.PLAIN, Math.max(14, 500 / SIZE / 2));
            for (int i = 0; i < SIZE; i++) {
                String[] row = br.readLine().split(" ");
                for (int j = 0; j < SIZE; j++) {
                    int state = Integer.parseInt(row[j]);
                    if (state == 1) { // Khôi phục ô đã mở
                        buttons[i][j].putClientProperty("isOpened", true);
                        buttons[i][j].setBackground(UIManager.getColor("Panel.background"));
                        buttons[i][j].setBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")));
                        if (board[i][j] > 0) {
                            buttons[i][j].setText(String.valueOf(board[i][j]));
                            buttons[i][j].setForeground(NUM_COLORS[board[i][j] - 1]);
                        }
                    } else if (state == 2) { // Khôi phục cờ
                        buttons[i][j].setFont(cellEmojiFont);
                        buttons[i][j].setText("🚩");
                        buttons[i][j].setForeground(Color.RED);
                    }
                }
            }
            mineLabel.setText("💣 " + (MINES - flagsPlaced));
            timeLabel.setText(String.format("⏳ %03d", timeElapsed));
            timer.start();
            file.delete(); // Xóa file sau khi đã khôi phục thành công
        } catch (Exception e) { file.delete(); }
    }
    private void playSound(String fileName) {
        new Thread(() -> {
            try {
                File soundFile = new File("sounds/" + fileName);
                if (!soundFile.exists()) return;

                AudioInputStream audioIn = AudioSystem.getAudioInputStream(soundFile);
                AudioFormat format = audioIn.getFormat();
                
                // Đọc toàn bộ dữ liệu byte của file âm thanh vào bộ nhớ
                byte[] audioBytes = audioIn.readAllBytes();
                
                int startOffset = 0;
                int bytesPerSample = format.getSampleSizeInBits() / 8;
                
                // Chỉ áp dụng thuật toán với định dạng PCM 16-bit phổ biến (WAV chuẩn)
                if (bytesPerSample == 2 && !format.isBigEndian()) {
                    int threshold = 300; // Ngưỡng độ lớn âm thanh để nhận diện (càng nhỏ càng nhạy)
                    int frameSize = format.getFrameSize();
                    
                    // Duyệt qua từng khung mẫu âm thanh (frame)
                    for (int i = 0; i < audioBytes.length - 1; i += frameSize) {
                        // Lấy giá trị biên độ âm thanh 16-bit (Little Endian)
                        short sample = (short) ((audioBytes[i + 1] << 8) | (audioBytes[i] & 0xFF));
                        
                        // Nếu vượt qua ngưỡng im lặng -> Đây là điểm bắt đầu có tiếng nhạc!
                        if (Math.abs(sample) > threshold) {
                            startOffset = i;
                            break;
                        }
                    }
                }

                // Tạo một luồng âm thanh mới đã được "gọt sạch" khoảng lặng ở đầu
                ByteArrayInputStream bais = new ByteArrayInputStream(audioBytes, startOffset, audioBytes.length - startOffset);
                AudioInputStream trimmedAudioIn = new AudioInputStream(bais, format, bais.available() / format.getFrameSize());

                // Phát âm thanh đã cắt
                Clip clip = AudioSystem.getClip();
                clip.open(trimmedAudioIn);
                clip.start();

            } catch (Exception e) {
                System.err.println("Lỗi tự động cắt & phát âm thanh [" + fileName + "]: " + e.getMessage());
            }
        }).start();
    }
    private void buildUI() {
        if (timer != null) timer.stop();
        getContentPane().removeAll();
        
        JPanel gamePanel = new JPanel(new BorderLayout(15, 15)); 
        gamePanel.setBorder(new EmptyBorder(15, 15, 15, 15));

        // --- THANH TRẠNG THÁI PHÍA TRÊN ---
        JPanel topPanel = new JPanel(new BorderLayout());
        topPanel.setBorder(BorderFactory.createCompoundBorder(
            UIManager.getBorder("TitledBorder.border"), 
            new EmptyBorder(10, 25, 10, 25)
        ));
        
        mineLabel = new JLabel("💣 " + MINES); 
        mineLabel.setFont(EMOJI_FONT_SMALL); 
        mineLabel.setForeground(new Color(192, 57, 43));
        
        timeLabel = new JLabel("⏳ 000"); 
        timeLabel.setFont(EMOJI_FONT_SMALL); 
        timeLabel.setForeground(new Color(41, 128, 185));
        
        smileButton = new JButton("😃"); 
        smileButton.setFont(EMOJI_FONT_LARGE); 
        smileButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        smileButton.putClientProperty("JButton.buttonType", "roundRect"); 
        smileButton.setFocusPainted(false);
        
        smileButton.addActionListener(e -> {
            if (!isPVPMode) startSinglePlayer(SIZE, MINES, currentMode);
            else if (isHost) {
                long seed = System.currentTimeMillis();
                sendNetworkMessage("INIT:" + SIZE + "," + MINES + "," + currentMode);
                sendNetworkMessage("SEED:" + seed);
                buildUI();                 
                generateBoardForPVP(seed); 
            }
        });

        topPanel.add(mineLabel, BorderLayout.WEST);
     // Khu vực chứa các nút chức năng (Hint, Auto, Heatmap)
        JButton hintBtn = new JButton("💡 Hint");
        hintBtn.setFont(new Font("Segoe UI Emoji", Font.BOLD, 14)); // Sửa chữ "Segoe UI" thành "Segoe UI Emoji"
        hintBtn.addActionListener(e -> provideHint());

        JButton heatmapBtn = new JButton("🔥 Heatmap");
        heatmapBtn.setFont(new Font("Segoe UI Emoji", Font.BOLD, 14)); // Thêm chữ Emoji
        heatmapBtn.addActionListener(e -> toggleHeatmap());

        JButton autoBtn = new JButton("🤖 Auto Play");
        autoBtn.setFont(new Font("Segoe UI Emoji", Font.BOLD, 14)); // Thêm chữ Emoji
        autoBtn.addActionListener(e -> {
            toggleAISolver();
            autoBtn.setText((aiTimer != null && aiTimer.isRunning()) ? "🛑 Stop AI" : "🤖 Auto Play");
        });

        JPanel centerPanel = new JPanel(new FlowLayout());
        centerPanel.add(hintBtn);
        centerPanel.add(smileButton);
        centerPanel.add(heatmapBtn);
        centerPanel.add(autoBtn);
     // Ẩn mấy nút gian lận này đi nếu đang trong PVP cho công bằng
        if (isPVPMode) {
            hintBtn.setVisible(false);
            heatmapBtn.setVisible(false);
            autoBtn.setVisible(false);
        }
        topPanel.add(centerPanel, BorderLayout.CENTER); // Thay thế dòng topPanel.add(smileButton,...) cũ
        topPanel.add(timeLabel, BorderLayout.EAST);
        gamePanel.add(topPanel, BorderLayout.NORTH);

        // --- KHU VỰC BÀN CỜ ---
        JPanel boardPanel = new JPanel(new GridLayout(SIZE, SIZE, 3, 3));
        buttons = new JButton[SIZE][SIZE];
        
        Font cellFont = new Font("Segoe UI", Font.BOLD, Math.max(14, 500 / SIZE / 2));
        Font cellEmojiFont = new Font("Segoe UI Emoji", Font.PLAIN, Math.max(14, 500 / SIZE / 2));

        for (int i = 0; i < SIZE; i++) {
            for (int j = 0; j < SIZE; j++) {
            	AnimatedButton btn = new AnimatedButton();
            	btn.setFont(cellFont); 
                btn.setFocusable(false);
                btn.putClientProperty("JButton.buttonType", "square"); 
                
            	buttons[i][j] = btn;
                final int x = i, y = j;

                btn.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseReleased(MouseEvent e) {
                        if (gameOver) return;
                        
                        // CHORD CLICK: Chỉ cần CLICK chuột giữa HOẶC CLICK chuột trái đơn vào ô ĐÃ MỞ
                        if ((SwingUtilities.isMiddleMouseButton(e) || SwingUtilities.isLeftMouseButton(e))
                                && Boolean.TRUE.equals(btn.getClientProperty("isOpened"))) {
                            executeChord(x, y);
                            return; // Thoát sớm để không chạy vào logic click ô chưa mở bên dưới
                        }
                        
                        // Logic click dành cho ô CHƯA MỞ
                        if (SwingUtilities.isRightMouseButton(e)) {
                            handleFlag(btn, cellEmojiFont);
                        } else if (SwingUtilities.isLeftMouseButton(e) && !btn.getText().equals("🚩")) {
                            reveal(x, y);
                        }
                    }
                });
                boardPanel.add(btn);
            }
        }
        gamePanel.add(boardPanel, BorderLayout.CENTER);

        // --- KHU VỰC PVP & CHAT ---
        if (isPVPMode) {
            setSize(1000, 700);
            myStatusLabel = new JLabel("Bạn: 0 ô | ⏳ 0s | 🚩 0");
            opponentStatusLabel = new JLabel("Đối thủ: 0 ô | ⏳ 0s | 🚩 0");
            JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
            splitPane.setLeftComponent(gamePanel);
            splitPane.setDividerSize(8);
            splitPane.setBorder(null);

            JPanel sidePanel = new JPanel(new BorderLayout(10, 10));
            sidePanel.setBorder(new EmptyBorder(15, 5, 15, 15));
         // Thanh đếm trận thắng PVP hiển thị nổi bật
            JPanel statsPanel = new JPanel(new GridLayout(3, 1, 5, 5));
            statsPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(243, 156, 18), 2, true),
                new EmptyBorder(10, 10, 10, 10)
            ));

            // DÙNG HTML ĐỂ TÁCH FONT CHỮ VÀ FONT EMOJI
            pvpWinLabel = new JLabel("Số trận thắng PVP: " + myStats.wins[4]);
            pvpWinLabel.setFont(new Font("Segoe UI", Font.BOLD, 18));
            pvpWinLabel.setForeground(new Color(211, 84, 0));

            myStatusLabel = new JLabel("<html><nobr><font face='Segoe UI'>Bạn: 0 ô | </font><font face='Segoe UI Emoji'>⏳</font><font face='Segoe UI'> 0s | </font><font face='Segoe UI Emoji'>🚩</font><font face='Segoe UI'> 0</font></nobr></html>");
            opponentStatusLabel = new JLabel("<html><nobr><font face='Segoe UI'>Đối thủ: 0 ô | </font><font face='Segoe UI Emoji'>⏳</font><font face='Segoe UI'> 0s | </font><font face='Segoe UI Emoji'>🚩</font><font face='Segoe UI'> 0</font></nobr></html>");
            myStatusLabel.setFont(new Font("Segoe UI", Font.BOLD, 14));
            opponentStatusLabel.setFont(new Font("Segoe UI", Font.BOLD, 14));

            statsPanel.add(pvpWinLabel);
            statsPanel.add(myStatusLabel);
            statsPanel.add(opponentStatusLabel);

            sidePanel.add(statsPanel, BorderLayout.NORTH);

            // Khu vực Chat
            JPanel chatContainer = new JPanel(new BorderLayout(6, 6));
            if (chatArea == null) { 
                chatArea = new JTextArea(); 
                chatArea.setEditable(false); 
                chatArea.setFont(new Font("Segoe UI", Font.PLAIN, 15));
                chatArea.setLineWrap(true);
                chatArea.setWrapStyleWord(true);
                chatArea.setMargin(new Insets(10, 10, 10, 10));
            }
            JScrollPane scrollChat = new JScrollPane(chatArea);
            scrollChat.setBorder(BorderFactory.createTitledBorder(null, "Phòng Chat Trận Đấu", 0, 0, MAIN_UI_FONT));
            chatContainer.add(scrollChat, BorderLayout.CENTER);

            if (chatInput == null) { 
                chatInput = new JTextField(); 
                chatInput.setFont(new Font("Segoe UI", Font.PLAIN, 15));
                chatInput.putClientProperty("JTextField.placeholderText", "Nhập tin nhắn và nhấn Enter..."); 
                chatInput.setPreferredSize(new Dimension(0, 42));
                chatInput.addActionListener(e -> sendChat()); 
            }
            chatContainer.add(chatInput, BorderLayout.SOUTH);

            sidePanel.add(chatContainer, BorderLayout.CENTER);

            splitPane.setRightComponent(sidePanel); 
            splitPane.setResizeWeight(0.65);
            add(splitPane);
        } else {
            int windowSize = Math.max(480, SIZE * 42 + 150);
            setSize(windowSize, windowSize + 30); 
            add(gamePanel);
        }
        setLocationRelativeTo(null); 
        revalidate(); repaint();
    }

    private void initGameParams() {
        this.board = new int[SIZE][SIZE]; this.cellsToOpen = SIZE * SIZE - MINES;
        this.flagsPlaced = 0; this.firstClick = !isPVPMode; this.gameOver = false; this.timeElapsed = 0;
        mineLabel.setText("💣 " + MINES); timeLabel.setText("⏳ 000"); smileButton.setText("😃");
        if(pvpWinLabel != null) pvpWinLabel.setText("🏆 Số trận thắng PVP: " + myStats.wins[4]);
        timer = new Timer(1000, e -> { 
            timeElapsed++; 
            timeLabel.setText(String.format("⏳ %03d", timeElapsed));
            
            // Chỉ cập nhật trạng thái nếu đang ở chế độ PVP
            if (isPVPMode && myStatusLabel != null) {
                int openedCells = (SIZE * SIZE) - MINES - cellsToOpen;
                
                // Áp dụng HTML format khi cập nhật số
                myStatusLabel.setText(String.format("<html><nobr><font face='Segoe UI'>Bạn: %d ô | </font><font face='Segoe UI Emoji'>⏳</font><font face='Segoe UI'> %ds | </font><font face='Segoe UI Emoji'>🚩</font><font face='Segoe UI'> %d</font></nobr></html>", openedCells, timeElapsed, flagsPlaced));
                // Gửi status cho đối thủ
                sendNetworkMessage("STATUS:" + timeElapsed + ":" + openedCells + ":" + flagsPlaced);
            }
        });
    }

    private void handleFlag(JButton btn, Font emojiFont) {
        if (Boolean.TRUE.equals(btn.getClientProperty("isOpened"))) return;
        if (btn.getText().equals("🚩")) { 
            btn.setText(""); 
            flagsPlaced--; 
        } else if (flagsPlaced < MINES) { 
            btn.setFont(emojiFont); 
            btn.setText("🚩"); 
            btn.setForeground(Color.RED);
            flagsPlaced++; 
        }
        mineLabel.setText("💣 " + (MINES - flagsPlaced));
        playSound("dragon-studio-riser-swoosh-transition-390289.wav");
        if (isHeatmapOn) updateHeatmap();
    }

    private void reveal(int x, int y) {
        if (firstClick && !isPVPMode) { initBoardAvoid(x, y); firstClick = false; timer.start(); } 
        else if (!timer.isRunning()) { timer.start(); }
        
        if (board[x][y] == -1) { handleLose(); } 
        else { openCell(x, y); if (cellsToOpen == 0) handleWin(); }
        if (isHeatmapOn) updateHeatmap();
    }

    private void handleLose() {
    	if (aiTimer != null) aiTimer.stop();
        gameOver = true; timer.stop(); smileButton.setText("😵");
        Font cellEmojiFont = new Font("Segoe UI Emoji", Font.PLAIN, Math.max(14, 500 / SIZE / 2));
        
        for(int i = 0; i < SIZE; i++) {
            for(int j = 0; j < SIZE; j++) {
                if(board[i][j] == -1) {
                    buttons[i][j].setFont(cellEmojiFont);
                    buttons[i][j].setText("💣");
                    buttons[i][j].setBackground(new Color(250, 177, 160)); // Màu đỏ pastel
                    buttons[i][j].setOpaque(true);
                }
            }
        }
        myStats.curStreak = 0;
        checkAchievements();
        saveHistoryToDB();
        if (isPVPMode) sendNetworkMessage("LOSE");
        playSound("soundreality-explosion-8-bit-9-314693.wav");
        JOptionPane.showMessageDialog(this, "Bùm! Bạn đã kích nổ một quả mìn rồi!");
    }
    private void showAchievementsDialog() {
        String[] columns = {"Tên Thành Tựu", "Mô tả điều kiện", "Trạng thái"};
        Object[][] data = {
            {"⚡ Speed Runner", "Chiến thắng một ván bất kỳ dưới 30 giây", myStats.achievements[0] == 1 ? "🎉 Đã mở" : "🔒 Chưa đạt"},
            {"🍀 Lucky Guy", "Chiến thắng ván đấu mà không cần cắm cờ", myStats.achievements[1] == 1 ? "🎉 Đã mở" : "🔒 Chưa đạt"},
            {"💣 Bom Expert", "Tích lũy tổng cộng 100 trận thắng chơi đơn", myStats.achievements[2] == 1 ? "🎉 Đã mở" : "🔒 Chưa đạt"},
            {"🔥 Win Streak x10", "Đạt chuỗi thắng liên tục từ 10 trận trở lên", myStats.achievements[3] == 1 ? "🎉 Đã mở" : "🔒 Chưa đạt"}
        };
        JTable table = new JTable(data, columns);
        table.setEnabled(false);
        JOptionPane.showMessageDialog(this, new JScrollPane(table), "Danh Sách Danh Hiệu Của Bạn", JOptionPane.PLAIN_MESSAGE);
    }
    private void handleWin() {
    	if (aiTimer != null) aiTimer.stop();
        gameOver = true; timer.stop(); smileButton.setText("😎");
        myStats.curStreak++;
        if (myStats.curStreak > myStats.maxStreak) myStats.maxStreak = myStats.curStreak;
        
        if (isPVPMode) {
            myStats.wins[4]++;
            if(pvpWinLabel != null) pvpWinLabel.setText("🏆 Số trận thắng PVP: " + myStats.wins[4]);
            sendNetworkMessage("WIN");
        } else {
            myStats.wins[currentMode]++;
            if (timeElapsed < myStats.fastest[currentMode]) myStats.fastest[currentMode] = timeElapsed;
        }
        
        saveHistoryToDB();
        playSound("freesound_community-piglevelwin2mp3-14800.wav");
        JOptionPane.showMessageDialog(this, "🎉 Chúc mừng! Bạn đã gỡ sạch mìn trong " + timeElapsed + " giây!");
    }

    private void openCell(int x, int y) {
        if (x < 0 || x >= SIZE || y < 0 || y >= SIZE) return;
        if (Boolean.TRUE.equals(buttons[x][y].getClientProperty("isOpened")) || buttons[x][y].getText().equals("🚩")) return;
        
        buttons[x][y].putClientProperty("isOpened", true); 
        buttons[x][y].setFont(new Font("Segoe UI", Font.BOLD, Math.max(14, 500 / SIZE / 2)));
        buttons[x][y].setBackground(UIManager.getColor("Panel.background")); 
        buttons[x][y].setBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")));
        cellsToOpen--;

        if (board[x][y] > 0) {
            buttons[x][y].setText(String.valueOf(board[x][y])); 
            buttons[x][y].setForeground(NUM_COLORS[board[x][y] - 1]);
        } else {
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) openCell(x + dx, y + dy);
        }
        playSound("freesound_community-ui-click-43196.wav");
    }

    private void initBoardAvoid(int safeX, int safeY) {
        Random rand = new Random(); int placed = 0;
        while (placed < MINES) {
            int x = rand.nextInt(SIZE), y = rand.nextInt(SIZE);
            if (Math.abs(x - safeX) <= 1 && Math.abs(y - safeY) <= 1) continue;
            if (board[x][y] == -1) continue;
            board[x][y] = -1; placed++;
        }
        calculateNumbers();
    }

    private void generateBoardForPVP(long seed) {
        initGameParams(); Random rand = new Random(seed); int placed = 0;
        while (placed < MINES) {
            int x = rand.nextInt(SIZE), y = rand.nextInt(SIZE);
            if (board[x][y] != -1) { board[x][y] = -1; placed++; }
        }
        calculateNumbers(); timer.start(); appendChat("[Hệ thống]: Trận đấu bắt đầu!");
    }

    private void calculateNumbers() {
        for (int i = 0; i < SIZE; i++) for (int j = 0; j < SIZE; j++) {
            if (board[i][j] == -1) continue;
            int count = 0;
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) {
                int nx = i + dx, ny = j + dy;
                if (nx >= 0 && nx < SIZE && ny >= 0 && ny < SIZE && board[nx][ny] == -1) count++;
            }
            board[i][j] = count;
        }
    }

    private void sendChat() {
        String msg = chatInput.getText().trim();
        if (!msg.isEmpty()) {
            appendChat(myStats.name + ": " + msg);
            sendNetworkMessage("CHAT:" + myStats.name + ":" + msg);
            chatInput.setText("");
        }
    }

    private void appendChat(String msg) {
        if (chatArea != null) { chatArea.append(msg + "\n"); chatArea.setCaretPosition(chatArea.getDocument().getLength()); }
    }

    private void sendNetworkMessage(String msg) { if (out != null) out.println(msg); }

    private void setupNetworkStreams() throws IOException {
        out = new PrintWriter(socket.getOutputStream(), true);
        in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
        
        new Thread(() -> {
            try {
                String line;
                while ((line = in.readLine()) != null) {
                    if (line.startsWith("INIT:")) {
                        String[] parts = line.substring(5).split(",");
                        this.SIZE = Integer.parseInt(parts[0]); 
                        this.MINES = Integer.parseInt(parts[1]); 
                        this.currentMode = Integer.parseInt(parts[2]);
                        this.board = new int[SIZE][SIZE];
                        SwingUtilities.invokeLater(this::buildUI);
                    } else if (line.startsWith("CHAT:")) {
                        String[] parts = line.substring(5).split(":", 2);
                        appendChat(parts[0] + ": " + parts[1]);
                    } else if (line.startsWith("SEED:")) {
                        long seed = Long.parseLong(line.substring(5));
                        SwingUtilities.invokeLater(() -> generateBoardForPVP(seed));
                    } else if (line.equals("LOSE")) {
                        gameOver = true; if (timer != null) timer.stop();
                        myStats.wins[4]++; myStats.curStreak++;
                        if (myStats.curStreak > myStats.maxStreak) myStats.maxStreak = myStats.curStreak;
                        saveHistoryToDB();
                        SwingUtilities.invokeLater(() -> {
                            if(pvpWinLabel != null) pvpWinLabel.setText("🏆 Số trận thắng PVP: " + myStats.wins[4]);
                            JOptionPane.showMessageDialog(this, "👑 Đối thủ đạp mìn! BẠN ĐÃ CHIẾN THẮNG!");
                        });
                    } else if (line.equals("WIN")) {
                        gameOver = true; if (timer != null) timer.stop();
                        myStats.curStreak = 0; saveHistoryToDB();
                        SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, "❌ Đối thủ gỡ hết mìn trước mất rồi! BẠN THUA TRẬN!"));
                    } else if (line.startsWith("STATUS:")) {
                        String[] stats = line.substring(7).split(":");
                        int oppTime = Integer.parseInt(stats[0]);
                        int oppOpened = Integer.parseInt(stats[1]);
                        int oppFlags = Integer.parseInt(stats[2]);
                        
                        SwingUtilities.invokeLater(() -> {
                            // Áp dụng HTML format khi nhận data từ đối thủ
                        	opponentStatusLabel.setText(String.format("<html><nobr><font face='Segoe UI'>Đối thủ: %d ô | </font><font face='Segoe UI Emoji'>⏳</font><font face='Segoe UI'> %ds | </font><font face='Segoe UI Emoji'>🚩</font><font face='Segoe UI'> %d</font></nobr></html>", oppOpened, oppTime, oppFlags));
                        });
                    }
                }
            } catch (Exception ex) { appendChat("[Hệ thống]: Mất kết nối đường truyền mạng."); }
        }).start();
    }

    private void closeNetwork() {
        try {
            if (out != null) out.close(); if (in != null) in.close();
            if (socket != null && !socket.isClosed()) socket.close();
            if (serverSocket != null && !serverSocket.isClosed()) serverSocket.close();
        } catch (IOException e) {}
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(Minesweeper::new);
    }
 // ==========================================
    // AI CORE & HEATMAP THUẬT TOÁN
    // ==========================================
    private double[][] calculateProbabilities() {
        double[][] prob = new double[SIZE][SIZE];
        for (int i = 0; i < SIZE; i++) java.util.Arrays.fill(prob[i], -1.0);

        int unknownCount = 0;
        int remainingMines = MINES - flagsPlaced;

        for (int i = 0; i < SIZE; i++) {
            for (int j = 0; j < SIZE; j++) {
                if (Boolean.TRUE.equals(buttons[i][j].getClientProperty("isOpened")) && board[i][j] > 0) {
                    int flags = 0, unrevealed = 0;
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dy = -1; dy <= 1; dy++) {
                            int nx = i + dx, ny = j + dy;
                            if (nx >= 0 && nx < SIZE && ny >= 0 && ny < SIZE) {
                                if (buttons[nx][ny].getText().equals("🚩")) flags++;
                                else if (!Boolean.TRUE.equals(buttons[nx][ny].getClientProperty("isOpened"))) unrevealed++;
                            }
                        }
                    }
                    if (unrevealed > 0) {
                        double localProb = (double) (board[i][j] - flags) / unrevealed;
                        for (int dx = -1; dx <= 1; dx++) {
                            for (int dy = -1; dy <= 1; dy++) {
                                int nx = i + dx, ny = j + dy;
                                if (nx >= 0 && nx < SIZE && ny >= 0 && ny < SIZE) {
                                    if (!Boolean.TRUE.equals(buttons[nx][ny].getClientProperty("isOpened")) && !buttons[nx][ny].getText().equals("🚩")) {
                                        prob[nx][ny] = Math.max(prob[nx][ny], localProb);
                                    }
                                }
                            }
                        }
                    }
                } else if (!Boolean.TRUE.equals(buttons[i][j].getClientProperty("isOpened")) && !buttons[i][j].getText().equals("🚩")) {
                    unknownCount++;
                }
            }
        }

        double baselineProb = unknownCount > 0 ? (double) Math.max(0, remainingMines) / unknownCount : 0;
        for (int i = 0; i < SIZE; i++) {
            for (int j = 0; j < SIZE; j++) {
                if (!Boolean.TRUE.equals(buttons[i][j].getClientProperty("isOpened")) && !buttons[i][j].getText().equals("🚩")) {
                    if (prob[i][j] == -1.0) prob[i][j] = Math.min(1.0, baselineProb);
                }
            }
        }
        return prob;
    }

    private void toggleHeatmap() {
        isHeatmapOn = !isHeatmapOn;
        if (isHeatmapOn) updateHeatmap();
        else updateBoardTheme(); 
    }

    private void updateHeatmap() {
        if (!isHeatmapOn || gameOver || isPVPMode) return; 
        double[][] prob = calculateProbabilities();
        for (int i = 0; i < SIZE; i++) {
            for (int j = 0; j < SIZE; j++) {
                if (!Boolean.TRUE.equals(buttons[i][j].getClientProperty("isOpened")) && !buttons[i][j].getText().equals("🚩")) {
                    double p = prob[i][j];
                    if (p >= 0) {
                        int r = (int) (255 * Math.min(1.0, 2.0 * p));
                        int g = (int) (255 * Math.min(1.0, 2.0 * (1.0 - p)));
                        buttons[i][j].setBackground(new Color(r, g, 0)); 
                    }
                }
            }
        }
    }

    private void toggleAISolver() {
        if (aiTimer != null && aiTimer.isRunning()) {
            aiTimer.stop();
        } else {
            if (gameOver || isPVPMode) return;
            aiTimer = new Timer(300, e -> aiStep()); // 300ms bot click 1 lần
            aiTimer.start();
        }
    }

    private void aiStep() {
        if (gameOver) { aiTimer.stop(); return; }
        boolean madeDeterministicMove = false;
        
        // 1. Dùng Logic để tìm nước đi an toàn
        for (int i = 0; i < SIZE; i++) {
            for (int j = 0; j < SIZE; j++) {
                if (Boolean.TRUE.equals(buttons[i][j].getClientProperty("isOpened")) && board[i][j] > 0) {
                    int flags = 0, unopened = 0;
                    for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) {
                        int nx = i + dx, ny = j + dy;
                        if (nx >= 0 && nx < SIZE && ny >= 0 && ny < SIZE) {
                            if (buttons[nx][ny].getText().equals("🚩")) flags++;
                            else if (!Boolean.TRUE.equals(buttons[nx][ny].getClientProperty("isOpened"))) unopened++;
                        }
                    }
                    if (flags == board[i][j] && unopened > 0) {
                        executeChord(i, j);
                        madeDeterministicMove = true;
                        return; 
                    }
                    if (flags + unopened == board[i][j] && unopened > 0) {
                        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) {
                            int nx = i + dx, ny = j + dy;
                            if (nx >= 0 && nx < SIZE && ny >= 0 && ny < SIZE) {
                                JButton btn = buttons[nx][ny];
                                if (!Boolean.TRUE.equals(btn.getClientProperty("isOpened")) && !btn.getText().equals("🚩")) {
                                    handleFlag(btn, new Font("Segoe UI Emoji", Font.PLAIN, Math.max(14, 500 / SIZE / 2)));
                                    madeDeterministicMove = true;
                                }
                            }
                        }
                        if (madeDeterministicMove) return;
                    }
                }
            }
        }

        // 2. Nếu bí logic, nhắm mắt chọn ô có tỉ lệ nổ (Prob) thấp nhất
        if (!madeDeterministicMove) {
            double[][] prob = calculateProbabilities();
            double minProb = 2.0; 
            int bestX = -1, bestY = -1;
            for (int i = 0; i < SIZE; i++) {
                for (int j = 0; j < SIZE; j++) {
                    if (!Boolean.TRUE.equals(buttons[i][j].getClientProperty("isOpened")) && !buttons[i][j].getText().equals("🚩")) {
                        if (prob[i][j] < minProb && prob[i][j] >= 0) {
                            minProb = prob[i][j];
                            bestX = i; bestY = j;
                        }
                    }
                }
            }
            if (bestX != -1 && bestY != -1) reveal(bestX, bestY);
            else aiTimer.stop();
        }
    }
}
class PlayerStats {
    String name;
    int[] wins = new int[5]; 
    int curStreak = 0, maxStreak = 0;
    int[] fastest = new int[4];
    // Thêm mảng thành tựu: 0: Speed Runner, 1: Lucky Guy, 2: Bom Expert, 3: Win Streak x10
    int[] achievements = new int[4]; 

    public PlayerStats(String name) {
        this.name = name;
        for(int i=0; i<4; i++) fastest[i] = 9999;
        for(int i=0; i<4; i++) achievements[i] = 0;
    }
}
class AnimatedButton extends JButton {
    private Color currentColor;
    private Color targetColor;
    private Timer colorTimer;

    public AnimatedButton() {
        super("");
        currentColor = UIManager.getColor("Button.background");
        if (currentColor == null) currentColor = new Color(223, 230, 233); // Fallback nếu lỗi
        setBackground(currentColor);
        
        // Timer chạy mỗi 15ms để nội suy (lerp) màu sắc tạo hiệu ứng Fade
        colorTimer = new Timer(15, e -> {
            int r = step(currentColor.getRed(), targetColor.getRed());
            int g = step(currentColor.getGreen(), targetColor.getGreen());
            int b = step(currentColor.getBlue(), targetColor.getBlue());
            currentColor = new Color(r, g, b);
            setBackground(currentColor);
            if (currentColor.equals(targetColor)) colorTimer.stop();
        });
    }

    private int step(int current, int target) {
        if (current < target) return Math.min(current + 5, target);
        if (current > target) return Math.max(current - 5, target);
        return current;
    }

    // Hàm gọi để kích hoạt animation
    public void fadeToColor(Color color) {
        this.targetColor = color;
        if (!colorTimer.isRunning()) colorTimer.start();
    }
}