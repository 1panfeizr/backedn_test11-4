# SpringBoot 点云数据处理后端项目

## 项目简介

这是一个基于SpringBoot的点云数据处理后端项目，主要用于电力线点云数据的处理和分析。项目集成了Python脚本进行点云数据处理，支持LAS文件的分割、电力线提取、RANSAC拟合等功能。

## 环境要求

### 必需环境
- **操作系统**: Windows 10/11 (项目仅支持Windows系统)
- **Java**: JDK 17 或更高版本
- **Maven**: 3.6+ 
- **MySQL**: 8.0+ 
- **Redis**: 6.0+
- **RabbitMQ**: 3.8+
- **Python**: 3.10+ (推荐使用Python 3.10)

### Python依赖包
```bash
pip install numpy open3d laspy scikit-learn scipy matplotlib tqdm
```

## 配置说明

### 1. 数据库配置

在 `src/main/resources/application.yml` 中修改数据库配置：

```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/project?serverTimeZone=UTC&characterEncoding=utf8&useUnicode=true&useSSL=false&allowPublicKeyRetrieval=true
    username: root  # 修改为你的MySQL用户名
    password: 123456  # 修改为你的MySQL密码
```

**⚠️ 重要：** 请确保MySQL中已创建名为 `project` 的数据库。

### 2. Redis配置

```yaml
spring:
  data:
    redis:
      host: localhost  # Redis服务器地址
      port: 6379       # Redis端口
```

### 3. RabbitMQ配置

```yaml
spring:
  rabbitmq:
    host: localhost    # RabbitMQ服务器地址
    port: 5672        # RabbitMQ端口
    username: guest    # RabbitMQ用户名
    password: guest   # RabbitMQ密码
```

### 4. 邮件服务配置

```yaml
spring:
  mail:
    host: smtp.qq.com
    port: 465
    username: 3159140248@qq.com
    password: qwagadoukdvndcce
    properties:
      mail:
        smtp:
          ssl:
            enable: true
```

**⚠️ 重要：** 如需使用邮件功能，请修改为你的实际邮箱和授权码。

### 5. ⚠️ 注意事项

**运行项目前请注意：**

#### 5.1 LAStools可执行文件
- 确保 `src/main/resources/python/lastools/` 目录下存在：
  - `lasinfo64.exe`
  - `lastile64.exe`
- 这些是Windows版本的可执行文件，项目仅支持Windows系统

#### 5.2 check.py文件说明
- Java代码中引用了 `check.py` 文件，但该文件不存在
- **不影响项目基本运行**，仅在特定功能调用时可能报错
- 如需完整功能，可后续补充此文件

#### 5.3 运行状态说明
- ✅ **LAStools可执行文件**：已存在，支持Windows系统
- ✅ **HTML模板文件**：已存在，支持文件处理功能
- ✅ **邮件服务配置**：已配置，支持用户注册验证
- ⚠️ **check.py文件**：缺失，但不影响基本功能

### 6. 文件存储路径配置

项目中有一些硬编码的文件路径，在Windows系统下可以正常运行：

#### 6.1 Python脚本路径硬编码

**文件：** `src/main/resources/python/1-lastile_wrapper.py`
```python
# 第17-18行，Windows路径格式
LASINFO_EXE = r"src\main\resources\python\lastools\lasinfo64.exe"
LASTILE_EXE = r"src\main\resources\python\lastools\lastile64.exe"
```

**文件：** `src/main/resources/python/2-process_tiles.py`
```python
# 第34-38行，Windows Python路径
potential_paths = [
    r"C:\Users\25235\AppData\Local\Programs\Python\Python310\python.exe",
    r"C:\Python310\python.exe",
    r"C:\Program Files\Python310\python.exe",
    r"C:\Program Files (x86)\Python310\python.exe",
    sys.executable
]
```

#### 6.2 Java代码中的硬编码路径

**文件：** `src/main/java/com/mi/project/util/PythonScriptExecutorUtil.java`
```java
// 第18行，Windows路径格式
private final String pythonScriptPath = "src\\main\\resources\\python\\check.py";
```

**文件：** `src/main/java/com/mi/project/service/serviceImpl/FileServiceImpl.java`
```java
// 第84行，Windows路径格式
String htmlSourcePath = "src/main/resources/json/ransac_json/test.html";
```

**文件：** `src/main/java/com/mi/project/util/CodeGenerator.java`
```java
// 第13行，数据库连接信息（开发工具，不影响运行）
FastAutoGenerator.create("jdbc:mysql://localhost:3306/project", "root", "mijiajie20040820")
```

## 快速启动指南

### 1. 克隆项目
```bash
git clone <项目地址>
cd SpringBoot源代码
```

### 2. 安装依赖服务

#### 安装MySQL
- 下载并安装MySQL 8.0+
- 创建数据库：`CREATE DATABASE project;`
- 确保MySQL服务正在运行

#### 安装Redis
- 下载并安装Redis 6.0+
- 启动Redis服务：`redis-server`

#### 安装RabbitMQ
- 下载并安装RabbitMQ 3.8+
- 启动RabbitMQ服务

### 3. 配置Python环境

#### 安装Python 3.10
推荐从官网下载安装：https://www.python.org/downloads/

**⚠️ 重要安装提示：**
- 安装时**务必勾选** "Add Python to PATH" 选项
- 或者手动将Python安装目录添加到系统环境变量PATH中
- 推荐安装路径：`C:\Python310\` 或 `C:\Program Files\Python310\`

#### 安装Python依赖
```bash
pip install numpy open3d laspy scikit-learn scipy matplotlib tqdm
```

#### 验证Python环境
```bash
# 在命令行中测试
python --version  # 应该显示Python 3.10.x
python -c "import sys; print(sys.executable)"  # 显示Python解释器路径
```

**如果python命令不可用，请检查：**
1. Python是否正确安装
2. 是否添加到系统PATH环境变量
3. 重启命令行窗口

### 4. 修改配置文件

按照上述配置说明，修改 `src/main/resources/application.yml` 中的相关配置。

### 5. 编译和运行

#### 使用Maven运行
```bash
# 编译项目
mvn clean compile

# 运行项目
mvn spring-boot:run
```

#### 使用IDE运行
- 导入项目到IDE（IntelliJ IDEA推荐）
- 运行 `ProjectApplication.java` 主类

### 6. 验证启动

访问以下URL验证服务是否正常启动：
- 应用主页：http://localhost:8080
- API文档：http://localhost:8080/swagger-ui.html
- 健康检查：http://localhost:8080/actuator/health

## 项目结构

```
src/
├── main/
│   ├── java/com/mi/project/
│   │   ├── common/          # 通用组件
│   │   ├── config/          # 配置类
│   │   ├── controller/      # 控制器
│   │   ├── dto/            # 数据传输对象
│   │   ├── entity/         # 实体类
│   │   ├── mapper/         # MyBatis映射器
│   │   ├── service/        # 业务服务
│   │   └── util/           # 工具类
│   └── resources/
│       ├── application.yml # 主配置文件
│       ├── mapper/         # MyBatis XML映射文件
│       ├── python/         # Python处理脚本
│       └── las/            # LAS文件存储目录
```

## API接口

项目提供RESTful API接口，主要包括：

- **用户管理**: `/api/user/**`
- **文件管理**: `/api/file/**`
- **元数据管理**: `/api/metadata/**`
- **点云数据管理**: `/api/pointdata/**`
- **电力线管理**: `/api/powerline/**`
- **电力塔管理**: `/api/powertower/**`

详细的API文档可通过Swagger UI查看：http://localhost:8080/swagger-ui.html

## 常见问题

### 1. 数据库连接失败
- 检查MySQL服务是否启动
- 验证数据库用户名密码是否正确
- 确认数据库 `project` 已创建

### 2. Redis连接失败
- 检查Redis服务是否启动
- 验证Redis端口是否正确（默认6379）

### 3. Python脚本执行失败
- 检查Python 3.10是否正确安装
- 验证Python依赖包是否安装完整：`pip list | findstr numpy`
- 确认Python已添加到系统PATH环境变量
- 测试Python命令：`python --version`
- **注意**：`check.py` 文件缺失不影响基本运行

### 4. LAStools可执行文件问题
- 检查 `src/main/resources/python/lastools/` 目录是否存在
- 确保 `lasinfo64.exe` 和 `lastile64.exe` 文件存在
- 这些是Windows版本的可执行文件

### 5. 文件上传失败
- 检查文件存储目录权限
- 验证文件大小是否超过限制（1GB）
- 确认文件格式是否支持

### 6. 邮件发送失败
- 检查邮箱配置是否正确
- 验证邮箱授权码是否有效
- 确认SMTP服务器设置正确

## 开发建议

### 1. 环境配置优化
建议将硬编码的配置项提取到配置文件中：

```yaml
# 在application.yml中添加
python:
  executable: python
  script-path: src/main/resources/python
  lastools-path: src/main/resources/python/lastools

file:
  storage-root: ./storage
  max-size: 1073741824  # 1GB
```

### 2. 路径配置化
将Java代码中的硬编码路径改为从配置文件读取：

```java
@Value("${python.script-path}")
private String pythonScriptPath;

@Value("${file.storage-root}")
private String storageRoot;
```

### 3. 环境变量支持
支持通过环境变量覆盖配置：

```yaml
spring:
  datasource:
    url: ${DB_URL:jdbc:mysql://localhost:3306/project}
    username: ${DB_USERNAME:root}
    password: ${DB_PASSWORD:123456}
```

## 许可证

本项目仅供学习和研究使用。

## 联系方式

如有问题，请联系项目维护者。

---

**注意**: 在部署到生产环境前，请务必修改所有硬编码的配置信息，包括数据库密码、邮箱配置、文件路径等，确保系统安全性。
