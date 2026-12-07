import React from 'react';
import ReactDOM from 'react-dom/client';
import { ShareViewer } from './ShareViewer.tsx';
import './share.css';

const rootElement = document.getElementById('root');
if (!rootElement) throw new Error('Failed to find the root element');

ReactDOM.createRoot(rootElement).render(
  <React.StrictMode>
    <ShareViewer />
  </React.StrictMode>
);
