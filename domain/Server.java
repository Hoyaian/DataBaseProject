package Server.Admin.domain;

import java.time.LocalDateTime;

public class Server {

    private Long serverId;       // 서버 ID (Primary Key)
    private String rackId;       // 랙 ID (Foreign Key)[cite: 2]
    private String name;         // 장비명[cite: 2]
    private String ipAddress;    // IP 주소[cite: 2]
    private String status;       // 상태 ('NORMAL' 또는 'ERROR')[cite: 2]
    private LocalDateTime createdAt; // 등록 일시[cite: 2]

    // 기본 생성자
    public Server() {}

    // Getters and Setters
    public Long getServerId() {
        return serverId;
    }

    public void setServerId(Long serverId) {
        this.serverId = serverId;
    }

    public String getRackId() {
        return rackId;
    }

    public void setRackId(String rackId) {
        this.rackId = rackId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}