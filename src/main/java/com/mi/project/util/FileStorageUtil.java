package com.mi.project.util;

import com.mi.project.entity.File;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
public class FileStorageUtil {
    // 移除OSS工具类依赖
    // @Resource
    // CloudUploadUtil cloudUploadUtil;

    // 本地存储根路径（从File实体获取）
    private static final String storagePath = new File().getPreFilePath();

    // 最大文件大小限制（1GB）
    private final long maxFileSize = 1024 * 1024 * 1024;

    /**
     * 存储文件（纯本地存储）
     * @param file 上传的文件
     * @param userName 用户名（用于构建存储目录）
     * @return 存储结果：包含相对路径、文件名、扩展名、本地访问路径等
     */
    public List<String> storeFile(MultipartFile file, String userName) {
        List<String> result = new ArrayList<>();
        try {
            // 验证文件（类型、大小等）
            validateFile(file);

            // 创建存储目录（按用户+日期分类）
            String datePath = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy/MM/dd"));
            String userPath = "user_" + userName;

            // 生成唯一文件名（避免重名）
            String originalFilename = file.getOriginalFilename();
            String extension = getFileExtension(originalFilename).toLowerCase();
            String storedFileName = UUID.randomUUID() + extension;

            // 构建完整存储路径
            Path uploadDir = Paths.get(storagePath, userPath, datePath);
            if (!Files.exists(uploadDir)) {
                Files.createDirectories(uploadDir); // 递归创建目录
            }

            // 相对路径（用于数据库存储或前端展示）
            String relativePath = userPath + "/" + datePath + "/" + storedFileName;
            Path targetPath = uploadDir.resolve(storedFileName);

            String finalLasPath;
            // 本地文件访问路径（根据项目静态资源配置，可改为HTTP访问路径）
            String fileLocalPath = targetPath.toAbsolutePath().toString();

            if (extension.equals(".zip")) {
                // 1. 保存zip文件到本地
                Files.copy(file.getInputStream(), targetPath, StandardCopyOption.REPLACE_EXISTING);

                // 2. 创建临时解压目录
                Path tempUnzipDir = Files.createTempDirectory("unzip_las_");

                // 3. 解压出第一个las文件
                Path lasPath = ZipLasExtractorUtil.extractFirstLasFileFromZip(targetPath, tempUnzipDir);
                if (lasPath == null) {
                    throw new IllegalArgumentException("zip包中未找到las文件");
                }
                finalLasPath = lasPath.toString();

                // 4. 将las文件复制到正式存储目录
                Path finalLasTarget = uploadDir.resolve(UUID.randomUUID() + ".las");
                Files.copy(lasPath, finalLasTarget, StandardCopyOption.REPLACE_EXISTING);

                // 5. 组装返回结果（全本地路径）
                result.add(relativePath); // zip的相对路径
                result.add(storedFileName); // zip文件名
                result.add(extension); // 文件扩展名
                result.add(fileLocalPath); // zip本地绝对路径
                result.add(finalLasTarget.toAbsolutePath().toString()); // las文件本地路径

                // 6. 清理临时文件
                try {
                    Files.deleteIfExists(lasPath);
                    Files.deleteIfExists(tempUnzipDir);
                } catch (Exception ignore) {
                    log.warn("临时文件清理失败", ignore);
                }
                return result;

            } else if (extension.equals(".las")) {
                // 直接保存las文件到本地
                Files.copy(file.getInputStream(), targetPath, StandardCopyOption.REPLACE_EXISTING);
                finalLasPath = targetPath.toString();

                log.info("文件存储成功: {}", relativePath);

                // 组装返回结果
                result.add(relativePath); // las的相对路径
                result.add(storedFileName); // las文件名
                result.add(extension); // 文件扩展名
                result.add(fileLocalPath); // las本地绝对路径
                result.add(finalLasPath); // 同fileLocalPath，保持结构一致
                return result;

            } else {
                throw new IllegalArgumentException("不支持的文件类型: " + extension + "，仅支持.las和.zip文件");
            }

        } catch (Exception e) {
            log.error("文件存储失败: {}", e.getMessage(), e); // 更新日志信息
            throw new RuntimeException("文件存储失败: " + e.getMessage(), e);
        }
    }

    /**
     * 验证文件合法性
     */
    private void validateFile(MultipartFile file) {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }

        if (file.getSize() > maxFileSize) {
            throw new IllegalArgumentException("文件大小超过限制: " + (maxFileSize / 1024 / 1024) + "MB");
        }

        String filename = file.getOriginalFilename();
        if (filename == null || filename.isEmpty()) {
            throw new IllegalArgumentException("文件名不能为空");
        }

        String extension = getFileExtension(filename).toLowerCase();
        if (!extension.equals(".las") && !extension.equals(".zip")) {
            throw new IllegalArgumentException("不支持的文件类型: " + extension + "，仅支持.las和.zip文件");
        }
    }

    /**
     * 获取文件扩展名
     */
    private String getFileExtension(String filename) {
        if (filename == null || filename.isEmpty()) {
            return "";
        }
        int lastDotIndex = filename.lastIndexOf('.');
        return (lastDotIndex == -1) ? "" : filename.substring(lastDotIndex);
    }

    /**
     * 删除本地文件
     */
    public void deleteFile(String relativePath) {
        try {
            Path filePath = Paths.get(storagePath, relativePath);
            if (Files.exists(filePath)) {
                Files.delete(filePath);
                log.info("文件删除成功: {}", relativePath);
            } else {
                log.warn("文件不存在，无需删除: {}", relativePath);
            }
        } catch (IOException e) {
            log.error("文件删除失败: {}", e.getMessage(), e);
        }
    }
}
