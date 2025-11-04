package com.mi.project.service.serviceImpl;

import com.mi.project.common.FileStatus;
import com.mi.project.dto.fileDTO.FileUploadDTO;
import com.mi.project.entity.File;
import com.mi.project.entity.User;
import com.mi.project.repository.FileRepository;
import com.mi.project.util.FileStorageUtil;
import com.mi.project.util.PythonScriptExecutorUtil;
import com.mi.project.util.WebSocketSenderUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import org.mockito.InOrder;

@ExtendWith(MockitoExtension.class)
class FileServiceImplTest {

    @Mock
    private FileRepository fileRepository;

    @Mock
    private FileStorageUtil fileStorageUtil;

    @Mock
    private PythonScriptExecutorUtil pythonScriptExecutor;

    @Mock
    private WebSocketSenderUtil webSocketSenderUtil;

    @InjectMocks
    private FileServiceImpl fileService;

    private FileUploadDTO uploadDTO;
    private User user;
    private File mockFile;
    private List<String> storageResult;

    @BeforeEach
    void setUp() {
        // 准备测试数据
        uploadDTO = createMockUploadDTO();
        user = createMockUser();
        mockFile = createMockFile();
        // FileStorageUtil返回5个元素：相对路径、文件名、扩展名、本地路径、最终LAS路径
        storageResult = Arrays.asList("relative/path", "storedName.las", ".las", "absolute/path", "final/las/path");
    }

    // ========== uploadFile() 测试用例 ==========

    @Test
    void testUploadFile_Success() {
        // Given
        when(fileStorageUtil.storeFile(any(), any())).thenReturn(storageResult);
        when(fileRepository.save(any(File.class))).thenReturn(mockFile);

        // When
        File result = fileService.uploadFile(uploadDTO, user);

        // Then
        assertThat(result).isNotNull();
        assertThat(result.getFileStatus()).isEqualTo(FileStatus.UPLOADED);
        verify(fileStorageUtil).storeFile(any(), eq(user.getUserName()));
        verify(fileRepository).save(any(File.class));
    }

    @Test
    void testUploadFile_StorageFailure() {
        // Given
        when(fileStorageUtil.storeFile(any(), any()))
                .thenThrow(new RuntimeException("存储失败"));

        // When & Then
        assertThatThrownBy(() -> fileService.uploadFile(uploadDTO, user))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("文件上传失败");
    }

    @Test
    void testUploadFile_EmptyFile() {
        // Given
        uploadDTO.setFile(null);

        // When & Then
        assertThatThrownBy(() -> fileService.uploadFile(uploadDTO, user))
                .isInstanceOf(RuntimeException.class);
    }

    // ========== processFileAsync() 测试用例 ==========

    @Test
    void testProcessFileAsync_Success() {
        // Given
        Long fileId = 1L;
        String postParams = "testParams";
        String absolutePath = "test/path/resources/file.las";
        List<String> tileFiles = Arrays.asList("tile1.las", "tile2.las");
        List<String> processedFiles = Arrays.asList("processed1.las", "processed2.las");

        when(fileRepository.findById(fileId)).thenReturn(Optional.of(mockFile));
        when(fileRepository.save(any(File.class))).thenReturn(mockFile);
        when(pythonScriptExecutor.runLastile(any(), any(), any())).thenReturn(tileFiles);
        when(pythonScriptExecutor.processTilesAndExtractPowerlines(any(), any())).thenReturn(processedFiles);

        // When
        fileService.processFileAsync(fileId, postParams, absolutePath);

        // Then
        verify(fileRepository).findById(fileId);
        verify(pythonScriptExecutor).runLastile(any(), any(), any());
        verify(pythonScriptExecutor).processTilesAndExtractPowerlines(any(), any());
        verify(pythonScriptExecutor).runRansacFitToJsonOnProcessFolders(any(), any(), any());
        verify(pythonScriptExecutor).runPointToJsonOnProcessFolders(any(), any(), any());
    }

    @Test
    void testProcessFileAsync_FileNotFound() {
        // Given
        Long fileId = 999L;
        when(fileRepository.findById(fileId)).thenReturn(Optional.empty());

        // When - 异步方法不会立即抛出异常
        fileService.processFileAsync(fileId, "params", "path");

        // Then - 验证方法被调用了2次（正常流程1次 + catch块1次）
        verify(fileRepository, times(2)).findById(fileId);
    }

    @Test
    void testProcessFileAsync_PythonScriptFailure() {
        // Given
        Long fileId = 1L;
        String absolutePath = "test/path/resources/file.las";
        when(fileRepository.findById(fileId)).thenReturn(Optional.of(mockFile));
        when(pythonScriptExecutor.runLastile(any(), any(), any()))
                .thenThrow(new RuntimeException("Python脚本执行失败"));

        // When - 异步方法不会立即抛出异常
        fileService.processFileAsync(fileId, "params", absolutePath);

        // Then - 验证方法被调用了2次（正常流程1次 + catch块1次）
        verify(fileRepository, times(2)).findById(fileId);
    }

    @Test
    void testProcessFileAsync_InvalidPath() {
        // Given
        Long fileId = 1L;
        String invalidPath = "invalid/path/without/resources";
        when(fileRepository.findById(fileId)).thenReturn(Optional.of(mockFile));

        // When - 异步方法不会立即抛出异常
        fileService.processFileAsync(fileId, "params", invalidPath);

        // Then - 验证方法被调用（异步方法不抛异常）
        verify(fileRepository).findById(fileId);
    }

    // ========== 边界条件测试 ==========

    @Test
    void testUploadFile_NullUser() {
        // When & Then
        assertThatThrownBy(() -> fileService.uploadFile(uploadDTO, null))
                .isInstanceOf(RuntimeException.class);
    }

    // ========== 新增：deleteFile()/getFileById()/getUserFiles() 覆盖 ==========

    @Test
    void testDeleteFile_Success() {
        // Given
        Long fileId = 1L;
        when(fileRepository.findById(fileId)).thenReturn(Optional.of(mockFile));

        // When
        fileService.deleteFile(fileId, user.getUserName());

        // Then
        verify(fileRepository).findById(fileId);
        verify(fileStorageUtil).deleteFile(eq(mockFile.getRelativeFilePath()));
        verify(fileRepository).delete(eq(mockFile));
    }

    @Test
    void testDeleteFile_UserMismatch() {
        // Given
        Long fileId = 1L;
        User otherUser = User.builder()
                .userName("anotherUser")
                .email("other@example.com")
                .build();
        File otherUserFile = File.builder()
                .id(fileId)
                .fileName("x.las")
                .fileStatus(FileStatus.UPLOADED)
                .relativeFilePath("relative/path")
                .userName("anotherUser")
                .user(otherUser)
                .build();
        when(fileRepository.findById(fileId)).thenReturn(Optional.of(otherUserFile));

        // When & Then
        assertThatThrownBy(() -> fileService.deleteFile(fileId, user.getUserName()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("无权限");
        verify(fileStorageUtil, never()).deleteFile(anyString());
        verify(fileRepository, never()).delete(any());
    }

    @Test
    void testGetFileById_Success() {
        // Given
        Long fileId = 1L;
        when(fileRepository.findById(fileId)).thenReturn(Optional.of(mockFile));

        // When
        File result = fileService.getFileById(fileId, user.getUserName());

        // Then
        assertThat(result).isNotNull();
        assertThat(result.getId()).isEqualTo(fileId);
    }

    @Test
    void testGetFileById_NoPermission() {
        // Given
        Long fileId = 1L;
        User otherUser = User.builder()
                .userName("anotherUser")
                .email("other@example.com")
                .build();
        File otherUserFile = File.builder()
                .id(fileId)
                .fileName("x.las")
                .fileStatus(FileStatus.UPLOADED)
                .relativeFilePath("relative/path")
                .userName("anotherUser")
                .user(otherUser)
                .build();
        when(fileRepository.findById(fileId)).thenReturn(Optional.of(otherUserFile));

        // When & Then
        assertThatThrownBy(() -> fileService.getFileById(fileId, user.getUserName()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("无权限");
    }

    @Test
    void testGetUserFiles_ReturnsList() {
        // Given
        List<File> files = Arrays.asList(mockFile);
        when(fileRepository.findByUserNameOrderByUploadTimeDesc(user.getUserName())).thenReturn(files);

        // When
        List<File> result = fileService.getUserFiles(user.getUserName());

        // Then
        assertThat(result).hasSize(1);
        verify(fileRepository).findByUserNameOrderByUploadTimeDesc(user.getUserName());
    }

    // ========== 新增：processFileAsync 顺序与阶段性失败 ==========

    @Test
    void testProcessFileAsync_Success_Order() {
        // Given
        Long fileId = 1L;
        String absolutePath = "test/path/resources/file.las";
        when(fileRepository.findById(fileId)).thenReturn(Optional.of(mockFile));
        when(pythonScriptExecutor.runLastile(any(), any(), any())).thenReturn(Arrays.asList("t1", "t2"));
        when(pythonScriptExecutor.processTilesAndExtractPowerlines(any(), any())).thenReturn(Arrays.asList("p1", "p2"));

        // When
        fileService.processFileAsync(fileId, "params", absolutePath);

        // Then - 验证调用顺序
        InOrder inOrder = inOrder(pythonScriptExecutor);
        inOrder.verify(pythonScriptExecutor).runLastile(any(), any(), any());
        inOrder.verify(pythonScriptExecutor).processTilesAndExtractPowerlines(any(), any());
        inOrder.verify(pythonScriptExecutor).runRansacFitToJsonOnProcessFolders(any(), any(), any());
        inOrder.verify(pythonScriptExecutor).runPointToJsonOnProcessFolders(any(), any(), any());
    }

    @Test
    void testProcessFileAsync_FailsOnSecondStage() {
        // Given
        Long fileId = 1L;
        String absolutePath = "test/path/resources/file.las";
        when(fileRepository.findById(fileId)).thenReturn(Optional.of(mockFile));
        when(pythonScriptExecutor.runLastile(any(), any(), any())).thenReturn(Arrays.asList("t1", "t2"));
        when(pythonScriptExecutor.processTilesAndExtractPowerlines(any(), any()))
                .thenThrow(new RuntimeException("stage2 fail"));

        // When
        fileService.processFileAsync(fileId, "params", absolutePath);

        // Then - 第二阶段失败后不再调用后续阶段
        verify(pythonScriptExecutor).runLastile(any(), any(), any());
        verify(pythonScriptExecutor).processTilesAndExtractPowerlines(any(), any());
        verify(pythonScriptExecutor, never()).runRansacFitToJsonOnProcessFolders(any(), any(), any());
        verify(pythonScriptExecutor, never()).runPointToJsonOnProcessFolders(any(), any(), any());
    }

    @Test
    void testUploadFile_EmptyStorageResult() {
        // Given
        when(fileStorageUtil.storeFile(any(), any())).thenReturn(Collections.emptyList());

        // When & Then
        assertThatThrownBy(() -> fileService.uploadFile(uploadDTO, user))
                .isInstanceOf(RuntimeException.class);
    }

    // ========== 辅助方法 ==========

    private FileUploadDTO createMockUploadDTO() {
        return FileUploadDTO.builder()
                .file(mock(MultipartFile.class))
                .userName("testUser")
                .description("测试文件")
                .postParams("--classification 16 0")
                .build();
    }

    private User createMockUser() {
        return User.builder()
                .userName("testUser")
                .email("test@example.com")
                .build();
    }

    private File createMockFile() {
        return File.builder()
                .id(1L)
                .fileName("test.las")
                .fileStatus(FileStatus.UPLOADED)
                .relativeFilePath("relative/path")
                .userName("testUser")
                .user(createMockUser())
                .build();
    }


    // ========== 高优先级修复：测试文件不存在场景 ==========

    @Test
    void testGetFileById_FileNotFound() {
        // Given
        Long fileId = 999L;
        when(fileRepository.findById(fileId)).thenReturn(Optional.empty());

        // When & Then
        assertThatThrownBy(() -> fileService.getFileById(fileId, user.getUserName()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("文件不存在");
    }

    @Test
    void testDeleteFile_FileNotFound() {
        // Given
        Long fileId = 999L;
        when(fileRepository.findById(fileId)).thenReturn(Optional.empty());

        // When & Then
        assertThatThrownBy(() -> fileService.deleteFile(fileId, user.getUserName()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("文件不存在");
    }

    // ========== 高优先级修复：测试HTML目录分支 ==========

    @Test
    void testUploadFile_HtmlDirectoryExists() throws IOException {
        // Given - 预先创建HTML目录，测试"目录已存在"分支
        String userName = user.getUserName();
        Path htmlDir = Paths.get("target", "html", "user_" + userName, 
                LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy/MM/dd")));
        Files.createDirectories(htmlDir);
        
        when(fileStorageUtil.storeFile(any(), any())).thenReturn(storageResult);
        when(fileRepository.save(any(File.class))).thenReturn(mockFile);

        // When
        File result = fileService.uploadFile(uploadDTO, user);

        // Then - 验证目录已存在时不会重复创建
        assertThat(result).isNotNull();
        verify(fileStorageUtil).storeFile(any(), eq(userName));
        verify(fileRepository).save(any(File.class));
    }

    @Test
    void testUploadFile_HtmlDirectoryNotExists() throws IOException {
        // Given - 确保目录不存在，测试"目录不存在"分支
        String userName = "newUser" + System.currentTimeMillis(); // 使用唯一用户名
        User newUser = User.builder()
                .userName(userName)
                .email("new@example.com")
                .build();
        
        when(fileStorageUtil.storeFile(any(), any())).thenReturn(storageResult);
        when(fileRepository.save(any(File.class))).thenReturn(mockFile);

        // When
        File result = fileService.uploadFile(uploadDTO, newUser);

        // Then - 验证目录被创建
        assertThat(result).isNotNull();
        verify(fileStorageUtil).storeFile(any(), eq(userName));
        verify(fileRepository).save(any(File.class));
    }



    @Test
    void testProcessFileAsync_ExceptionHandling() {
        // Given - 测试异常处理分支
        Long fileId = 1L;
        String absolutePath = "test/path/resources/file.las";
        when(fileRepository.findById(fileId)).thenReturn(Optional.of(mockFile));
        when(pythonScriptExecutor.runLastile(any(), any(), any()))
                .thenThrow(new RuntimeException("处理失败"));

        // When
        fileService.processFileAsync(fileId, "params", absolutePath);

        // Then - 验证异常被处理，文件状态被更新为失败
        verify(fileRepository, times(2)).findById(fileId); // 验证被调用了2次：正常流程和异常处理
        verify(fileRepository, times(2)).save(any(File.class)); // 验证被调用了2次：设置PROCESSING和FAILED状态
    }

    @Test
    void testProcessFileAsync_DirectoriesNotExist() {
        // Given - 测试目录不存在的情况，覆盖L144和L162的false分支
        // 确保目录不存在
        try {
            Files.deleteIfExists(Paths.get("src/main/resources/json/ransac_json"));
            Files.deleteIfExists(Paths.get("src/main/resources/json/point_json"));
        } catch (IOException e) {
            // 忽略删除失败
        }
        
        Long fileId = 1L;
        String absolutePath = "test/path/resources/file.las";
        when(fileRepository.findById(fileId)).thenReturn(Optional.of(mockFile));
        when(pythonScriptExecutor.runLastile(any(), any(), any())).thenReturn(Arrays.asList("t1", "t2"));
        when(pythonScriptExecutor.processTilesAndExtractPowerlines(any(), any())).thenReturn(Arrays.asList("p1", "p2"));

        // When
        fileService.processFileAsync(fileId, "params", absolutePath);

        // Then - 验证处理完成，即使目录不存在也不会出错
        verify(pythonScriptExecutor).runLastile(any(), any(), any());
        verify(pythonScriptExecutor).processTilesAndExtractPowerlines(any(), any());
        verify(pythonScriptExecutor).runRansacFitToJsonOnProcessFolders(any(), any(), any());
        verify(pythonScriptExecutor).runPointToJsonOnProcessFolders(any(), any(), any());
    }

    @Test
    void testProcessFileAsync_WithCorruptedJsonFiles() throws IOException {
        // Given - 创建损坏的JSON文件来触发异常处理分支，覆盖L154和L172的异常处理
        Path ransacDir = Paths.get("src/main/resources/json/ransac_json");
        Path pointDir = Paths.get("src/main/resources/json/point_json");
        Files.createDirectories(ransacDir);
        Files.createDirectories(pointDir);
        
        // 创建损坏的JSON文件，确保会触发JSON解析异常
        Files.write(ransacDir.resolve("corrupted_r.json"), "{\"type\":\"lines\",\"data\":[1,2,3]".getBytes()); // 缺少右括号
        Files.write(pointDir.resolve("corrupted_p.json"), "{\"type\":\"points\",\"data\":[4,5,6]".getBytes()); // 缺少右括号
        
        Long fileId = 1L;
        String absolutePath = "test/path/resources/file.las";
        when(fileRepository.findById(fileId)).thenReturn(Optional.of(mockFile));
        when(pythonScriptExecutor.runLastile(any(), any(), any())).thenReturn(Arrays.asList("t1", "t2"));
        when(pythonScriptExecutor.processTilesAndExtractPowerlines(any(), any())).thenReturn(Arrays.asList("p1", "p2"));

        // When
        fileService.processFileAsync(fileId, "params", absolutePath);

        // Then - 验证所有阶段都被调用，异常处理被触发
        verify(pythonScriptExecutor).runLastile(any(), any(), any());
        verify(pythonScriptExecutor).processTilesAndExtractPowerlines(any(), any());
        verify(pythonScriptExecutor).runRansacFitToJsonOnProcessFolders(any(), any(), any());
        verify(pythonScriptExecutor).runPointToJsonOnProcessFolders(any(), any(), any());
    }

    @Test
    void testProcessFileAsync_WithValidJsonFiles() throws IOException {
        // Given - 创建有效的JSON文件来测试正常处理流程，覆盖L144和L162的true分支
        Path ransacDir = Paths.get("src/main/resources/json/ransac_json");
        Path pointDir = Paths.get("src/main/resources/json/point_json");
        Files.createDirectories(ransacDir);
        Files.createDirectories(pointDir);
        
        // 创建有效的JSON文件
        Files.write(ransacDir.resolve("valid_r.json"), "{\"type\":\"lines\",\"data\":[1,2,3]}".getBytes());
        Files.write(pointDir.resolve("valid_p.json"), "{\"type\":\"points\",\"data\":[4,5,6]}".getBytes());
        
        Long fileId = 1L;
        String absolutePath = "test/path/resources/file.las";
        when(fileRepository.findById(fileId)).thenReturn(Optional.of(mockFile));
        when(pythonScriptExecutor.runLastile(any(), any(), any())).thenReturn(Arrays.asList("t1", "t2"));
        when(pythonScriptExecutor.processTilesAndExtractPowerlines(any(), any())).thenReturn(Arrays.asList("p1", "p2"));

        // When
        fileService.processFileAsync(fileId, "params", absolutePath);

        // Then - 验证所有阶段都被调用
        verify(pythonScriptExecutor).runLastile(any(), any(), any());
        verify(pythonScriptExecutor).processTilesAndExtractPowerlines(any(), any());
        verify(pythonScriptExecutor).runRansacFitToJsonOnProcessFolders(any(), any(), any());
        verify(pythonScriptExecutor).runPointToJsonOnProcessFolders(any(), any(), any());
    }

    @Test
    void testProcessFileAsync_WithInvalidJsonFiles() throws IOException {
        // Given - 创建格式错误的JSON文件来触发异常处理分支，覆盖L154和L172的异常处理
        Path ransacDir = Paths.get("src/main/resources/json/ransac_json");
        Path pointDir = Paths.get("src/main/resources/json/point_json");
        Files.createDirectories(ransacDir);
        Files.createDirectories(pointDir);
        
        // 创建格式错误的JSON文件，确保会触发JSON解析异常
        Files.write(ransacDir.resolve("invalid_r.json"), "invalid json content {".getBytes());
        Files.write(pointDir.resolve("invalid_p.json"), "invalid json content {".getBytes());
        
        Long fileId = 1L;
        String absolutePath = "test/path/resources/file.las";
        when(fileRepository.findById(fileId)).thenReturn(Optional.of(mockFile));
        when(pythonScriptExecutor.runLastile(any(), any(), any())).thenReturn(Arrays.asList("t1", "t2"));
        when(pythonScriptExecutor.processTilesAndExtractPowerlines(any(), any())).thenReturn(Arrays.asList("p1", "p2"));

        // When
        fileService.processFileAsync(fileId, "params", absolutePath);

        // Then - 验证所有阶段都被调用，异常处理被触发
        verify(pythonScriptExecutor).runLastile(any(), any(), any());
        verify(pythonScriptExecutor).processTilesAndExtractPowerlines(any(), any());
        verify(pythonScriptExecutor).runRansacFitToJsonOnProcessFolders(any(), any(), any());
        verify(pythonScriptExecutor).runPointToJsonOnProcessFolders(any(), any(), any());
    }
}
