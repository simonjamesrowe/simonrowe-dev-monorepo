import { Download, FileText, Mic, Trash2, Video } from 'lucide-react';
import { useState } from 'react';

import { downloadConcernEvidence, useConcernEvidenceUrl } from '../../hooks/api/useConcerns';
import type { ConcernEvidence } from '../../types/concerns';

import { shortHash, sizeText, stampText } from './concernText';

/**
 * One file kept as evidence: a picture, a player for a voice note or video, or a link for a
 * PDF, with when it was added and its fingerprint. The bytes are fetched with the sign-in and
 * shown from an object URL, so the file never has an address of its own.
 */
export function EvidenceItem({
  familyId,
  concernId,
  evidence,
  onRemove,
  removing,
}: {
  familyId: string;
  concernId: string;
  evidence: ConcernEvidence;
  onRemove?: () => void;
  removing?: boolean;
}) {
  const { url, failed } = useConcernEvidenceUrl(familyId, concernId, evidence.id);
  const [confirming, setConfirming] = useState(false);
  const kind = evidence.mimeType.split('/')[0];

  const preview = () => {
    if (failed) return <p className="concern-evidence__failed">This file could not be loaded.</p>;
    if (!url) return <div className="concern-evidence__loading" aria-hidden="true" />;
    if (kind === 'image') {
      return (
        <a href={url} target="_blank" rel="noreferrer" className="concern-evidence__thumb">
          <img src={url} alt={evidence.fileName} />
        </a>
      );
    }
    if (kind === 'audio') {
      return (
        <div className="concern-evidence__media">
          <Mic size={16} aria-hidden="true" />
          <audio controls preload="metadata" src={url} aria-label={evidence.fileName} />
        </div>
      );
    }
    if (kind === 'video') {
      return (
        <div className="concern-evidence__media">
          <Video size={16} aria-hidden="true" />
          <video controls preload="metadata" src={url} aria-label={evidence.fileName} />
        </div>
      );
    }
    return (
      <a href={url} target="_blank" rel="noreferrer" className="concern-evidence__doc">
        <FileText size={18} aria-hidden="true" /> Open {evidence.fileName}
      </a>
    );
  };

  return (
    <li className="concern-evidence__item">
      {preview()}
      <div className="concern-evidence__meta">
        <span className="concern-evidence__name">{evidence.fileName}</span>
        <span className="concern-evidence__facts">
          {sizeText(evidence.size)} · added {stampText(evidence.uploadedAt)} ·{' '}
          <span title={`SHA-256 ${evidence.sha256}`}>fingerprint {shortHash(evidence.sha256)}</span>
        </span>
      </div>
      <div className="concern-evidence__actions">
        <button
          type="button"
          className="cp-icon-button"
          aria-label={`Download ${evidence.fileName}`}
          onClick={() => void downloadConcernEvidence(familyId, concernId, evidence)}
        >
          <Download size={16} aria-hidden="true" />
        </button>
        {onRemove && (confirming ? (
          <>
            <button type="button" className="cp-button cp-button--danger cp-button--sm" onClick={onRemove} disabled={removing}>
              Remove
            </button>
            <button type="button" className="cp-button cp-button--quiet cp-button--sm" onClick={() => setConfirming(false)}>
              Keep
            </button>
          </>
        ) : (
          <button
            type="button"
            className="cp-icon-button"
            aria-label={`Remove ${evidence.fileName}`}
            onClick={() => setConfirming(true)}
          >
            <Trash2 size={16} aria-hidden="true" />
          </button>
        ))}
      </div>
    </li>
  );
}
