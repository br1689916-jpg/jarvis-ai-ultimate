'use strict';

const { initializeApp } = require('firebase-admin/app');
const { getAuth } = require('firebase-admin/auth');
const { getFirestore } = require('firebase-admin/firestore');
const { onRequest } = require('firebase-functions/v2/https');

initializeApp();

const REGION = 'asia-south1';

/**
 * Public liveness endpoint. It intentionally reveals no project or account data.
 */
exports.healthCheck = onRequest({ region: REGION }, (_req, res) => {
  res.status(200).json({ ok: true, service: 'jarvis-social-backend' });
});

/**
 * Returns only connection flags for the signed-in JARVIS user.
 * OAuth access/refresh tokens are never returned to the Android client.
 */
exports.socialIntegrationStatus = onRequest(
  { region: REGION, cors: false },
  async (req, res) => {
    if (req.method !== 'GET') {
      res.set('Allow', 'GET').status(405).json({ error: 'method_not_allowed' });
      return;
    }

    const authorization = req.get('authorization') || '';
    const match = authorization.match(/^Bearer\s+(.+)$/i);
    if (!match) {
      res.status(401).json({ error: 'authentication_required' });
      return;
    }

    try {
      const decoded = await getAuth().verifyIdToken(match[1]);
      const db = getFirestore();
      const base = db.collection('users').doc(decoded.uid)
        .collection('socialConnections');

      const [instagram, youtube] = await Promise.all([
        base.doc('instagram').get(),
        base.doc('youtube').get()
      ]);

      res.status(200).json({
        instagram: { connected: instagram.exists && instagram.get('connected') === true },
        youtube: { connected: youtube.exists && youtube.get('connected') === true }
      });
    } catch (_error) {
      // Do not expose token validation or database internals to clients.
      res.status(401).json({ error: 'invalid_or_expired_session' });
    }
  }
);
