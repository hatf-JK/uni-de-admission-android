package com.example

import android.app.Application
import com.example.agent.AdmissionsOrchestrator
import com.example.data.AppDatabase
import com.example.data.KnowledgePackRepository
import com.example.llm.LlmGateway
import com.example.security.KeyVault

class UniAdvisorApp : Application() {
    lateinit var packRepo: KnowledgePackRepository
        private set
    lateinit var db: AppDatabase
        private set
    lateinit var keyVault: KeyVault
        private set
    lateinit var gateway: LlmGateway
        private set
    lateinit var orchestrator: AdmissionsOrchestrator
        private set

    override fun onCreate() {
        super.onCreate()
        packRepo = KnowledgePackRepository(applicationContext)
        db = AppDatabase(applicationContext)
        keyVault = KeyVault(applicationContext)
        gateway = LlmGateway(keyVault)
        orchestrator = AdmissionsOrchestrator(packRepo, db, gateway)
    }
}
