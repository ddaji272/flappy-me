package com.example.flappybird

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    // Khai báo biến gameView
    private lateinit var gameView: GameView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Khởi tạo GameView
        gameView = GameView(this)

        // Set GameView làm giao diện chính hiển thị toàn màn hình
        // Thay vì dùng file XML mặc định (setContentView(R.layout.activity_main))
        setContentView(gameView)
    }

    // Khi ứng dụng đang chạy trên màn hình
    override fun onResume() {
        super.onResume()
        gameView.resume()
    }

    // Khi ứng dụng bị ẩn đi (người dùng thoát ra home hoặc có cuộc gọi tới)
    override fun onPause() {
        super.onPause()
        gameView.pause()
    }
}