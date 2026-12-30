import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'

import { App } from './App'
import '../styles.css'

/**
 * Brainwave's entry point (spec 060), served at notlearningisconcerning.simonrowe.dev.
 *
 * Unlike the other entries it starts no analytics and no session replay, and shows no consent bar:
 * the people using it are children. Auth0 is loaded only by the grown-ups' pages.
 */
createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter>
      <div className="brainwave-app">
        <App />
      </div>
    </BrowserRouter>
  </StrictMode>,
)
