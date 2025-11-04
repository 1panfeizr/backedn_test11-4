package com.mi.project.service.serviceImpl;

import com.mi.project.common.FileStatus;
import com.mi.project.dto.fileDTO.FileUploadDTO;
import com.mi.project.entity.File;
import com.mi.project.entity.User;
import com.mi.project.mapper.FileMapper;
import com.mi.project.repository.FileRepository;
import com.mi.project.service.IFileService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.mi.project.util.FileStorageUtil;
import com.mi.project.util.PythonScriptExecutorUtil;
import com.mi.project.util.WebSocketSenderUtil;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.List;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author JackBlack
 * @since 2025-07-14
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileServiceImpl extends ServiceImpl<FileMapper, File> implements IFileService {

    // 1. 移除阿里云OSS工具类依赖（关键修改）
    // @Resource
    // CloudUploadUtil cloudUploadUtil;

    private final FileRepository fileRepository;
    private final FileStorageUtil fileStorageUtil;
    private final PythonScriptExecutorUtil pythonScriptExecutor;

    // 本地存储根路径（与FileStorageUtil保持一致，可从配置或File实体获取）
    private static final String STORAGE_ROOT = new File().getPreFilePath();

    @Override
    @Transactional
    public File uploadFile(FileUploadDTO uploadDTO, User user) {
        try {
            MultipartFile multipartFile = uploadDTO.getFile();

            // 调用本地存储工具类，获取存储结果（已无OSS逻辑）
            List<String> result = fileStorageUtil.storeFile(multipartFile, user.getUserName());

            // 创建文件记录（fileUrl赋值为本地绝对路径，而非OSS URL）
            LocalDateTime localDateTime = LocalDateTime.now();
            File file = File.builder()
                    .fileName(multipartFile.getOriginalFilename())
                    .storedFileName(result.get(1)) // 本地存储的唯一文件名
                    .processStartTime(localDateTime)
                    .relativeFilePath(result.get(0)) // 本地相对路径（用于删除）
                    .userName(uploadDTO.getUserName())
                    .uploadTime(LocalDateTime.now())
                    .fileUrl(result.get(3)) // 关键修改：存储本地绝对路径（如C:/xxx/xxx.las）
                    .fileStatus(FileStatus.UPLOADED) // 已上传状态
                    .fileType(result.get(2)) // 文件类型（.las/.zip）
                    .fileSize((int) multipartFile.getSize())
                    .user(user)
                    .build();

            // 保存文件记录到数据库
            File savedFile = fileRepository.save(file);

            // 异步处理文件（无需修改，逻辑与存储方式无关）
            processFileAsync(savedFile.getId(), uploadDTO.getPostParams(), result.get(4));

            // 2. 关键修改：删除OSS上传HTML逻辑，改为本地保存HTML（如需保留此功能）
            String htmlSourcePath = "src/main/resources/json/ransac_json/test.html";
            String htmlFileName = "test.html";
            // 构建HTML本地存储路径（如：根路径/html/用户名/日期/文件名）
            Path htmlTargetDir = Paths.get(STORAGE_ROOT, "html", "user_" + user.getUserName(),
                    LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy/MM/dd")));
            if (!Files.exists(htmlTargetDir)) {
                Files.createDirectories(htmlTargetDir); // 递归创建目录
            }
            Path htmlTargetPath = htmlTargetDir.resolve(htmlFileName);
            // 复制HTML文件到本地存储目录
            Files.copy(Paths.get(htmlSourcePath), htmlTargetPath, StandardCopyOption.REPLACE_EXISTING);
            // 记录HTML的本地路径（而非OSS URL）
            savedFile.setProcessResult(htmlTargetPath.toAbsolutePath().toString());

            log.info("文件上传成功: {} (ID: {})", multipartFile.getOriginalFilename(), savedFile.getId());
            savedFile.setProcessEndTime(LocalDateTime.now());
            return savedFile;

        } catch (Exception e) {
            log.error("文件上传失败: {}", e.getMessage(), e);
            throw new RuntimeException("文件上传失败: " + e.getMessage());
        }
    }

    @Override
    @Async
    @Transactional
    public void processFileAsync(Long fileId, String postParams, String absolutePath) {
        try {
            File file = fileRepository.findById(fileId)
                    .orElseThrow(() -> new RuntimeException("文件不存在"));

            // 更新状态为处理中
            file.setFileStatus(FileStatus.PROCESSING);
            fileRepository.save(file);

            WebSocketSenderUtil.sendJsonToAll("{\"type\": \"start\"}");
            log.info("开始处理文件: {} (ID: {})", file.getFileName(), fileId);

            // Python脚本处理逻辑（无需修改，与存储方式无关）
            int index = absolutePath.indexOf("resources");
            String desiredPath = absolutePath.substring(0, index + "resources".length()) + "\\json\\" + file.getRelativeFilePath();
            String jsonPath = desiredPath.replaceAll("\\.las$", ".json");

            String outputDir = "src/main/resources/tilefiles";
            String outputPrefix = "tile";
            List<String> tileFiles = pythonScriptExecutor.runLastile(absolutePath, outputDir, outputPrefix);

            String processDir = "src/main/resources/process";
            List<String> processedLasFiles = pythonScriptExecutor.processTilesAndExtractPowerlines(tileFiles, processDir);

            String normJsonPath = "src/main/resources/tilefiles/tile_threejs_params.json";
            String ransacJsonDir = "src\\main\\resources\\json\\ransac_json";
            String pointJsonDir = "src\\main\\resources\\json\\point_json";

            pythonScriptExecutor.runRansacFitToJsonOnProcessFolders(processDir, normJsonPath, ransacJsonDir);
            pythonScriptExecutor.runPointToJsonOnProcessFolders(processDir, normJsonPath, pointJsonDir);

            // WebSocket发送JSON逻辑（无需修改）
            java.io.File ransacDir = new java.io.File(ransacJsonDir);
            if (ransacDir.exists() && ransacDir.isDirectory()) {
                java.io.File[] ransacJsonFiles = ransacDir.listFiles((dir, name) -> name.endsWith(".json"));
                if (ransacJsonFiles != null) {
                    for (java.io.File jsonFile : ransacJsonFiles) {
                        try {
                            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                            String fileContent = java.nio.file.Files.readString(java.nio.file.Paths.get(jsonFile.getAbsolutePath()));
                            com.fasterxml.jackson.databind.node.ObjectNode node = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(fileContent);
                            node.put("type", "lines");
                            WebSocketSenderUtil.sendJsonToAll(node.toString());
                        } catch (Exception e) {
                            log.error("WebSocket发送JSON失败（lines）: {}", e.getMessage(), e);
                        }
                    }
                }
            }

            java.io.File pointDir = new java.io.File(pointJsonDir);
            if (pointDir.exists() && pointDir.isDirectory()) {
                java.io.File[] pointJsonFiles = pointDir.listFiles((dir, name) -> name.endsWith(".json"));
                if (pointJsonFiles != null) {
                    for (java.io.File jsonFile : pointJsonFiles) {
                        try {
                            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                            String fileContent = java.nio.file.Files.readString(java.nio.file.Paths.get(jsonFile.getAbsolutePath()));
                            com.fasterxml.jackson.databind.node.ObjectNode node = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(fileContent);
                            node.put("type", "points");
                            WebSocketSenderUtil.sendJsonToAll(node.toString());
                        } catch (Exception e) {
                            log.error("WebSocket发送JSON失败（points）: {}", e.getMessage(), e);
                        }
                    }
                }
            }

            // 更新处理结果为“完成”
            file.setFileStatus(FileStatus.COMPLETED);
            fileRepository.save(file);
            log.info("文件处理完成: {} (ID: {})", file.getFileName(), fileId);

        } catch (Exception e) {
            log.error("文件处理失败: {}", e.getMessage(), e);
            // 更新为失败状态
            fileRepository.findById(fileId).ifPresent(file -> {
                file.setFileStatus(FileStatus.FAILED);
                file.setProcessResult("处理失败: " + e.getMessage());
                fileRepository.save(file);
            });
        }
    }

    // 以下方法无需修改（与存储方式无关）
    @Override
    public List<File> getUserFiles(String userName) {
        return fileRepository.findByUserNameOrderByUploadTimeDesc(userName);
    }

    @Override
    public File getFileById(Long fileId, String userName) {
        File file = fileRepository.findById(fileId)
                .orElseThrow(() -> new RuntimeException("文件不存在"));

        log.info("当前用户: {}, 文件所属用户: {}", userName, file.getUser().getUserName());
        // 检查文件权限
        if (!file.getUserName().equals(userName)) {
            throw new RuntimeException("无权限访问此文件");
        }
        return file;
    }

    @Override
    @Transactional
    public void deleteFile(Long fileId, String userName) {
        File file = fileRepository.findById(fileId)
                .orElseThrow(() -> new RuntimeException("文件不存在"));

        // 检查文件权限
        if (!file.getUserName().equals(userName)) {
            throw new RuntimeException("无权限删除此文件");
        }
        log.info("删除文件: 用户={}, 文件ID={}", userName, fileId);

        // 调用本地存储工具类删除物理文件
        fileStorageUtil.deleteFile(file.getRelativeFilePath());
        // 删除数据库记录
        fileRepository.delete(file);

        log.info("文件删除成功: {} (ID: {})", file.getFileName(), fileId);
    }

//    // 辅助方法：获取文件扩展名（无需修改）
//    private String getFileExtension(String filename) {
//        if (filename == null || filename.isEmpty()) {
//            return "";
//        }
//        int lastDotIndex = filename.lastIndexOf('.');
//        return (lastDotIndex == -1) ? "" : filename.substring(lastDotIndex);
//    }
}