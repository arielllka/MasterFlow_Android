package com.ariellka.masterflow.di

import com.ariellka.masterflow.data.repository.RoomClientRepository
import com.ariellka.masterflow.feature.clients.domain.ClientRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ClientsModule {
    @Binds @Singleton
    abstract fun clientsRepository(implementation: RoomClientRepository): ClientRepository
}
