package pos.controller;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URL;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ResourceBundle;

import javafx.application.Platform;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.AnchorPane;
import javafx.stage.Stage;

import pos.model.DBconnection;
import pos.util.AlertUtil;
import session.UserSession;

public class DashboardController implements Initializable {

    // Header
    @FXML private Label adminName;
    @FXML private Label roleText;

    // Layout
    @FXML private AnchorPane sidebarContainer;
    @FXML private AnchorPane rootPane;
    @FXML private AnchorPane contentArea;

    // Overview cards
    @FXML private Label lblTotalSalesToday;
    @FXML private Label lblSalesVsYesterday;
    @FXML private Label lblTransactionsToday;
    @FXML private Label lblItemsSoldToday;
    @FXML private Label lblLowStockCount;

    // Bottom table
    @FXML private TableView<RecentTxnRow> tblRecent;
    @FXML private TableColumn<RecentTxnRow, String> colDate;
    @FXML private TableColumn<RecentTxnRow, String> colReceipt;
    @FXML private TableColumn<RecentTxnRow, Integer> colItems;
    @FXML private TableColumn<RecentTxnRow, String> colTotal;

    private Connection conn;

    private static final DateTimeFormatter DT_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        conn = DBconnection.getConnection();

        loadSidebar();

        adminName.setText(UserSession.getEmail());
        roleText.setText(UserSession.getRole());

        setupRecentTable();

        refreshDashboard();
        wireShortcuts();
    }

    private void loadSidebar() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/pos/sidebar/sidebar.fxml"));
            AnchorPane sidebar = loader.load();
            sidebarContainer.getChildren().setAll(sidebar);

            AnchorPane.setTopAnchor(sidebar, 0.0);
            AnchorPane.setBottomAnchor(sidebar, 0.0);
            AnchorPane.setLeftAnchor(sidebar, 0.0);
            AnchorPane.setRightAnchor(sidebar, 0.0);

        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void setupRecentTable() {
        if (tblRecent == null) return;

        colDate.setCellValueFactory(d -> d.getValue().dateTimeProperty());
        colReceipt.setCellValueFactory(d -> d.getValue().receiptNoProperty());
        colItems.setCellValueFactory(d -> d.getValue().itemsProperty().asObject());
        colTotal.setCellValueFactory(d -> d.getValue().totalProperty());

        tblRecent.setItems(FXCollections.observableArrayList());
    }

    private void refreshDashboard() {
        loadOverviewCards();
        loadRecentTransactions(20);
    }

    private void loadOverviewCards() {
        try {
            LocalDate today = LocalDate.now();
            LocalDate yesterday = today.minusDays(1);

            BigDecimal todaySales = getSalesTotal(today);
            BigDecimal yesterdaySales = getSalesTotal(yesterday);

            int txnToday = getTransactionCount(today);
            int itemsToday = getItemsSold(today);
            int lowStock = getLowStockCount();

            lblTotalSalesToday.setText("₱ " + money(todaySales));
            lblTransactionsToday.setText(String.valueOf(txnToday));
            lblItemsSoldToday.setText(String.valueOf(itemsToday));
            lblLowStockCount.setText(String.valueOf(lowStock));

            lblSalesVsYesterday.setText(calcVsYesterdayText(todaySales, yesterdaySales));

        } catch (Exception e) {
            e.printStackTrace();
            AlertUtil.error("Dashboard Error", "Failed to load dashboard stats.\n" + e.getMessage());
        }
    }

    // ---------- Recent Transactions ----------
    private void loadRecentTransactions(int limit) {
        if (tblRecent == null) return;

        ObservableList<RecentTxnRow> rows = FXCollections.observableArrayList();

        // Groups lines by receiptNo, uses MIN(createdAt) as receipt time
        String sql =
            "SELECT MIN(createdAt) AS createdAt, receiptNo, " +
            "       COALESCE(SUM(quantity),0) AS items, " +
            "       COALESCE(SUM(total),0) AS total " +
            "FROM sale " +
            "GROUP BY receiptNo " +
            "ORDER BY createdAt DESC " +
            "LIMIT ?";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String createdAt = rs.getString("createdAt");
                    String receipt = rs.getString("receiptNo");
                    int items = rs.getInt("items");

                    BigDecimal total = rs.getBigDecimal("total");
                    if (total == null) total = BigDecimal.ZERO;

                    rows.add(new RecentTxnRow(
                            createdAt == null ? "-" : createdAt,
                            receipt == null ? "-" : receipt,
                            items,
                            "₱ " + money(total)
                    ));
                }
            }

            tblRecent.setItems(rows);

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // ---------- Queries ----------
    private BigDecimal getSalesTotal(LocalDate date) throws Exception {
        String sql =
            "SELECT COALESCE(SUM(total),0) AS totalSales " +
            "FROM sale " +
            "WHERE DATE(createdAt)=?";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, java.sql.Date.valueOf(date));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    BigDecimal v = rs.getBigDecimal("totalSales");
                    return v != null ? v : BigDecimal.ZERO;
                }
            }
        }
        return BigDecimal.ZERO;
    }

    private int getTransactionCount(LocalDate date) throws Exception {
        String sql =
            "SELECT COUNT(DISTINCT receiptNo) AS txnCount " +
            "FROM sale " +
            "WHERE DATE(createdAt)=?";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, java.sql.Date.valueOf(date));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt("txnCount") : 0;
            }
        }
    }

    private int getItemsSold(LocalDate date) throws Exception {
        String sql =
            "SELECT COALESCE(SUM(quantity),0) AS itemsSold " +
            "FROM sale " +
            "WHERE DATE(createdAt)=?";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, java.sql.Date.valueOf(date));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt("itemsSold") : 0;
            }
        }
    }

    private int getLowStockCount() throws Exception {
        String sql =
            "SELECT COUNT(*) AS lowStock " +
            "FROM product " +
            "WHERE isActive=1 AND currentStock <= reorderLevel";

        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt("lowStock") : 0;
        }
    }

    // ---------- Helpers ----------
    private String money(BigDecimal amount) {
        if (amount == null) amount = BigDecimal.ZERO;
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private String calcVsYesterdayText(BigDecimal today, BigDecimal yesterday) {
        if (today == null) today = BigDecimal.ZERO;
        if (yesterday == null) yesterday = BigDecimal.ZERO;

        if (yesterday.compareTo(BigDecimal.ZERO) == 0) {
            return (today.compareTo(BigDecimal.ZERO) == 0) ? "+0% vs yesterday" : "+100% vs yesterday";
        }

        BigDecimal diff = today.subtract(yesterday);
        BigDecimal pct = diff.multiply(BigDecimal.valueOf(100))
                             .divide(yesterday, 2, RoundingMode.HALF_UP);

        String sign = pct.compareTo(BigDecimal.ZERO) >= 0 ? "+" : "";
        return sign + pct.toPlainString() + "% vs yesterday";
    }

    // ---------- Shortcuts ----------
    private void openWindow(String fxml, String title) {
        try {
            Parent root = FXMLLoader.load(getClass().getResource(fxml));
            Stage stage = new Stage();
            stage.setTitle(title);
            stage.setScene(new Scene(root));
            stage.show();
        } catch (Exception e) {
            e.printStackTrace();
            AlertUtil.error("Navigation Error", "Cannot open: " + title + "\n" + e.getMessage());
        }
    }

    private void wireShortcuts() {
        Platform.runLater(() -> {
            if (rootPane == null || rootPane.getScene() == null) return;

            rootPane.getScene().getAccelerators().put(
                new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.F1),
                () -> openWindow("/pos/view/Transaction.fxml", "Transaction")
            );

            rootPane.getScene().getAccelerators().put(
                new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.F2),
                () -> openWindow("/pos/view/Product.fxml", "Products")
            );

            rootPane.getScene().getAccelerators().put(
                new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.F3),
                () -> openWindow("/pos/view/Reports.fxml", "Reports")
            );
        });
    }

    // ---------- Table Row Model ----------
    public static class RecentTxnRow {
        private final SimpleStringProperty dateTime = new SimpleStringProperty("-");
        private final SimpleStringProperty receiptNo = new SimpleStringProperty("-");
        private final SimpleIntegerProperty items = new SimpleIntegerProperty(0);
        private final SimpleStringProperty total = new SimpleStringProperty("₱ 0.00");

        public RecentTxnRow(String dateTime, String receiptNo, int items, String total) {
            this.dateTime.set(dateTime);
            this.receiptNo.set(receiptNo);
            this.items.set(items);
            this.total.set(total);
        }

        public SimpleStringProperty dateTimeProperty() { return dateTime; }
        public SimpleStringProperty receiptNoProperty() { return receiptNo; }
        public SimpleIntegerProperty itemsProperty() { return items; }
        public SimpleStringProperty totalProperty() { return total; }
    }
}
