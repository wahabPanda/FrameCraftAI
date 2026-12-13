package com.framecraft.ai.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {

    @Query("SELECT * FROM projects ORDER BY createdAtEpochMs DESC")
    fun observeAllProjects(): Flow<List<ProjectEntity>>

    @Transaction
    @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
    fun observeProjectWithScenes(projectId: String): Flow<ProjectWithScenes?>

    @Transaction
    @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
    suspend fun getProjectWithScenes(projectId: String): ProjectWithScenes?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: ProjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScenes(scenes: List<SceneEntity>)

    @Query("DELETE FROM scenes WHERE projectId = :projectId")
    suspend fun deleteScenesForProject(projectId: String)

    @Query("DELETE FROM projects WHERE id = :projectId")
    suspend fun deleteProjectById(projectId: String)

    @Query(
        "UPDATE projects SET videoPath = :videoPath, thumbnailPath = :thumbnailPath, " +
            "captionStyle = :captionStyle, watermark = :watermark, statusName = :statusName " +
            "WHERE id = :projectId"
    )
    suspend fun updateRenderedArtifacts(
        projectId: String,
        videoPath: String?,
        thumbnailPath: String?,
        captionStyle: com.framecraft.ai.domain.model.CaptionStyleConfig,
        watermark: com.framecraft.ai.domain.model.WatermarkConfig,
        statusName: String
    )

    @Transaction
    suspend fun saveProjectWithScenes(project: ProjectEntity, scenes: List<SceneEntity>) {
        insertProject(project)
        deleteScenesForProject(project.id)
        insertScenes(scenes)
    }
}
