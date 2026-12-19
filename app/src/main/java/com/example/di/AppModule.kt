package com.example.di

import android.content.Context
import androidx.room.Room
import com.example.data.PlantRepository
import com.example.data.local.PtwDao
import com.example.data.local.PtwDatabase
import com.example.data.local.PtwLocalStore
import com.example.sensors.LocationAndCompassManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun providePtwDatabase(@ApplicationContext context: Context): PtwDatabase {
        return Room.databaseBuilder(
            context,
            PtwDatabase::class.java,
            "dgs_zme_ptw.db"
        ).addMigrations(PtwDatabase.MIGRATION_1_2, PtwDatabase.MIGRATION_2_3)
            .fallbackToDestructiveMigration(dropAllTables = false)
            .build()
    }

    @Provides
    @Singleton
    fun providePtwDao(db: PtwDatabase): PtwDao = db.ptwDao()

    @Provides
    @Singleton
    fun providePtwLocalStore(
        @ApplicationContext context: Context,
        dao: PtwDao
    ): PtwLocalStore = PtwLocalStore(context, dao)

    @Provides
    @Singleton
    fun providePlantRepository(
        @ApplicationContext context: Context
    ): PlantRepository = PlantRepository(context)

    @Provides
    @Singleton
    fun provideLocationManager(
        @ApplicationContext context: Context
    ): LocationAndCompassManager = LocationAndCompassManager(context)
}
