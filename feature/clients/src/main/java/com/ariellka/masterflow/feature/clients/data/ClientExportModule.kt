package com.ariellka.masterflow.feature.clients.data

import com.ariellka.masterflow.feature.clients.domain.ClientExportStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ClientExportModule {
    @Binds @Singleton
    abstract fun exportStore(implementation: AndroidClientExportStore): ClientExportStore
}
