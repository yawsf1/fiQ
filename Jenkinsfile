// Every stage calls scripts/test.sh or Docker, so anything that fails here can be repeated locally with the same command.
pipeline {
  agent any
  options {
    timestamps()
    timeout(time: 90, unit: 'MINUTES')
    disableConcurrentBuilds()
    buildDiscarder(logRotator(numToKeepStr: '15'))
  }
  triggers { pollSCM('H/5 * * * *') } // a push to main starts a build
  // Both are off so that a push can be checked on a small computer. Tick them before a release: without them a green build says nothing about the browser or the images.
  parameters {
    booleanParam(name: 'E2E', defaultValue: false, description: 'Start the full stack and run the browser tests (about 4 GB of free memory)')
    booleanParam(name: 'SECURITY', defaultValue: false, description: 'Scan images and sources (downloads the Trivy databases)')
  }
  environment {
    CI = 'true'
    COMPOSE_PROJECT_NAME = 'fiq-ci'
    FIQ_PORT = '18088'
    MAILPIT_PORT = '18025'
    FIQ_RATE_LIMIT_FACTOR = '50'
    E2E_URL = 'http://localhost:18088'
    NODE_IMAGE = 'node:24-bookworm-slim'
    HOST_USER = "${sh(script: 'echo $(id -u):$(id -g)', returnStdout: true).trim()}"
  }
  stages {
    stage('Checkout') { steps { checkout scm } }
    stage('Prepare environment') {
      steps { sh 'docker version --format "Docker {{.Server.Version}}" && rm -f .env && ./scripts/setup.sh' } // throwaway secrets for this build
    }
    stage('Dependencies') {
      steps { sh 'docker run --rm -u $HOST_USER -e HOME=/tmp -v "$PWD:/w" -w /w/frontend $NODE_IMAGE npm ci --no-fund --no-audit' }
    }
    stage('Static checks') {
      parallel {
        stage('Backend formatting and warnings') { steps { sh './scripts/test.sh static' } }
        stage('Frontend formatting, lint, types') {
          steps { sh 'docker run --rm -u $HOST_USER -e HOME=/tmp -v "$PWD:/w" -w /w/frontend $NODE_IMAGE sh -c "npm run locales && npm run format:check && npm run lint && npm run typecheck"' }
        }
      }
    }
    stage('Backend unit tests') { steps { sh './scripts/test.sh unit' } }
    stage('Backend integration tests') { steps { sh './scripts/test.sh integration' } }
    stage('Frontend tests') {
      steps { sh 'docker run --rm -u $HOST_USER -e HOME=/tmp -v "$PWD:/w" -w /w/frontend $NODE_IMAGE npm test -- --reporter=default --reporter=junit --outputFile=test-results/unit.xml' }
    }
    stage('Frontend build') {
      steps { sh 'docker run --rm -u $HOST_USER -e HOME=/tmp -v "$PWD:/w" -w /w/frontend $NODE_IMAGE npm run build' }
    }
    stage('AI evaluation') { steps { sh './scripts/test.sh ai' } }
    stage('Images') { steps { sh 'docker compose build' } }
    stage('Security checks') {
      when { expression { params.SECURITY } }
      steps {
        sh './scripts/test.sh security'
        sh 'docker run --rm -u $HOST_USER -e HOME=/tmp -v "$PWD:/w" -w /w/frontend $NODE_IMAGE npm audit --omit=dev --audit-level=high'
      }
    }
    stage('Full stack') {
      when { expression { params.E2E } }
      stages {
        stage('Start') { steps { sh 'docker compose up -d --wait --wait-timeout 420' } }
        stage('API contracts') {
          steps { sh 'docker run --rm --network host -u $HOST_USER -e HOME=/tmp -e GATEWAY=$E2E_URL -v "$PWD:/w" -w /w/frontend $NODE_IMAGE npm run contracts -- --check' }
        }
        stage('Browser tests') {
          steps {
            sh '''
              version=$(sed -n '/"node_modules\\/@playwright\\/test"/,/version/s/.*"version": "\\(.*\\)".*/\\1/p' frontend/package-lock.json)
              docker run --rm --network host --ipc host -u $HOST_USER -e HOME=/tmp -e CI -e E2E_URL -e MAILPIT_URL=http://localhost:$MAILPIT_PORT \
                -v "$PWD:/w" -w /w/frontend mcr.microsoft.com/playwright:v$version-noble npx playwright test
            '''
          }
        }
      }
    }
  }
  post {
    always {
      junit allowEmptyResults: true, testResults: '.test-work/backend/*/target/*-reports/TEST-*.xml, frontend/test-results/*.xml'
      archiveArtifacts allowEmptyArchive: true, artifacts: 'docs/ai-evaluation-results.md, frontend/playwright-report/**, frontend/test-results/**'
      sh 'docker compose logs --no-color --tail 400 > stack.log 2>&1 || true; docker compose down -v --remove-orphans || true'
      archiveArtifacts allowEmptyArchive: true, artifacts: 'stack.log'
    }
  }
}
