package pos.model;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import session.UserSession;

public class DBconnection {

    private static final String URL = "jdbc:mysql://localhost/pos_lagmay";
    private static final String USER = "root";
    private static final String PASSWORD = "";

    private static Connection connection = null;

    public static Connection getConnection() {
        if (connection != null) return connection;

        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            connection = DriverManager.getConnection(URL, USER, PASSWORD);
        } catch (ClassNotFoundException | SQLException e) {
            System.out.println("Database connection failed: " + e.getMessage());
        }
        return connection;
    }
}
