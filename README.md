# 📊 ANALYZEPANEL
### AI-Driven Educational Analytics & Performance Tracking System

[![Java](https://img.shields.io/badge/Java-25-orange?style=for-the-badge&logo=openjdk)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.0.2-6DB33F?style=for-the-badge&logo=springboot)](https://spring.io/projects/spring-boot)
[![React](https://img.shields.io/badge/React-19.2-61DAFB?style=for-the-badge&logo=react)](https://react.dev/)
[![Tailwind CSS](https://img.shields.io/badge/Tailwind_4.0-38B2AC?style=for-the-badge&logo=tailwind-css)](https://tailwindcss.com/)

---

## 🌐 Language / Dil
- [English](#-english)
- [Türkçe](#-türkçe)

---

## 🇺🇸 English

### 📝 Overview
**ANALYZEPANEL** is a next-generation educational management platform designed to bridge the gap between raw student data and actionable academic insights. The system reads PDF report cards directly from their own text and layout data, with no external AI service and no per-analysis cost.

Built on a **Modular Monolith** architecture with **Java 25 (Virtual Threads)**, it ensures high concurrency and enterprise-grade scalability.

### ✨ Core Features
*   📄 **Zero-Cost PDF Extraction:** Exam data is parsed straight from the PDF text layer — offline, deterministic, milliseconds per file.
*   📈 **Cumulative Growth Tracking:** Dynamic visualization of student progress with interactive Recharts.
*   🏛️ **SaaS-Ready Hierarchy:** Specialized dashboards for Managers, Teachers, and Students.
*   🎯 **Strategic Insight Engine:** Rule-based "Global Summaries" computed from the student's own results.

### 🛠️ Tech Stack
- **Backend:** Java 25, Spring Boot 4.0.2, PostgreSQL 17, Flyway, JJWT, Apache PDFBox.
- **Frontend:** React 19.2, Vite 6, Tailwind CSS 4.0, Recharts, Lucide React.

### 🔧 Quick Start
1. **Database:** `docker-compose up -d`
2. **Backend:**
   ```bash
   cd backend && ./mvnw clean spring-boot:run
   ```
3. **Frontend:**
   ```bash
   cd frontend && npm install && npm run dev
   ```

---

## 🇹🇷 Türkçe

### 📝 Genel Bakış
**ANALYZEPANEL**, ham öğrenci verilerini anlamlı akademik içgörülere dönüştürmek için tasarlanmış yeni nesil bir eğitim yönetim platformudur. Sistem, PDF karneleri kendi metin ve yerleşim verisinden doğrudan okur; dış bir yapay zeka servisi kullanmaz ve analiz başına ücret doğurmaz.

**Java 25 (Virtual Threads)** ve **Modüler Monolit** mimarisi üzerine inşa edilen sistem, yüksek performans ve kurumsal ölçeklenebilirlik sağlar.

### ✨ Temel Özellikler
*   📄 **Sıfır Maliyetli PDF Ayrıştırma:** Sınav verisi PDF'in metin katmanından doğrudan okunur — çevrimdışı, deterministik, dosya başına milisaniyeler.
*   📈 **Kümülatif Gelişim Takibi:** Etkileşimli Recharts grafikleri ile dinamik gelişim izleme.
*   🏛️ **Hiyerarşik Yönetim:** Yönetici, Öğretmen ve Öğrenci rolleri için özelleştirilmiş paneller.
*   🎯 **Stratejik Analiz Motoru:** Öğrencinin kendi sonuçlarından hesaplanan kural tabanlı "Küresel Özet".

### 🛠️ Teknoloji Yığını
- **Backend:** Java 25, Spring Boot 4.0.2, PostgreSQL 17, Flyway, JJWT, Apache PDFBox.
- **Frontend:** React 19.2, Vite 6, Tailwind CSS 4.0, Recharts, Lucide React.

### 🔧 Hızlı Kurulum
1. **Veritabanı:** `docker-compose up -d`
2. **Sunucu (Backend):**
   ```bash
   cd backend && ./mvnw clean spring-boot:run
   ```
3. **Arayüz (Frontend):**
   ```bash
   cd frontend && npm install && npm run dev
   ```

---
© 2026 ANALYZEPANEL Platform. Developed with precision and modern engineering standards.
